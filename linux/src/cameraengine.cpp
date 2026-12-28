#include "cameraengine.h"

#include <QDBusConnection>
#include <QDBusMessage>
#include <QDateTime>
#include <QDesktopServices>
#include <QDir>
#include <QFile>
#include <QStandardPaths>
#include <QUrl>
#include <QVariantMap>

#include <gst/app/gstappsrc.h>
#include <gst/video/video.h>

namespace {

constexpr int kScanIntervalMs = 1000;
constexpr int kPollIntervalMs = 200;
constexpr int kNoImageDelayMs = 5000;

// Renvoie le message d'erreur du pipeline, ou une chaîne vide.
QString pipelineError(GstElement *pipeline)
{
    GstBus *bus = gst_element_get_bus(pipeline);
    GstMessage *message = gst_bus_pop_filtered(
        bus, GstMessageType(GST_MESSAGE_ERROR | GST_MESSAGE_EOS));
    gst_object_unref(bus);
    if (!message)
        return {};
    QString text = QStringLiteral("end of stream");
    if (GST_MESSAGE_TYPE(message) == GST_MESSAGE_ERROR) {
        GError *error = nullptr;
        gchar *debug = nullptr;
        gst_message_parse_error(message, &error, &debug);
        text = QString::fromUtf8(error->message);
        qWarning("GStreamer: %s (%s)", error->message, debug ? debug : "");
        g_error_free(error);
        g_free(debug);
    }
    gst_message_unref(message);
    return text;
}

} // namespace

CameraEngine::CameraEngine(const QString &mediaDirectory, bool demo, QObject *parent)
    : QObject(parent), m_mediaDirectory(mediaDirectory), m_demo(demo)
{
    connect(&m_scanTimer, &QTimer::timeout, this, &CameraEngine::scanDevices);
    connect(&m_pollTimer, &QTimer::timeout, this, &CameraEngine::poll);
}

CameraEngine::~CameraEngine()
{
    stopPreview();
}

QString CameraEngine::defaultMediaDirectory()
{
    return QStandardPaths::writableLocation(QStandardPaths::PicturesLocation)
        + QStringLiteral("/Endoscope");
}

void CameraEngine::start()
{
    setStatus(tr("Plug in your USB endoscope"));
    if (m_demo) {
        m_cameras = {{QString(), tr("Simulated camera"),
                      {{true, QSize(1280, 720)}, {true, QSize(640, 480)}, {false, QSize(640, 480)}}}};
        emit camerasChanged();
        selectCamera(0);
        return;
    }
    scanDevices();
    m_scanTimer.start(kScanIntervalMs);
}

QStringList CameraEngine::cameraNames() const
{
    QStringList names;
    for (const CameraDevice &camera : m_cameras)
        names.append(camera.name);
    return names;
}

QStringList CameraEngine::modeNames() const
{
    QStringList names;
    if (m_cameraIndex >= 0) {
        for (const VideoMode &mode : m_cameras[m_cameraIndex].modes)
            names.append(mode.label());
    }
    return names;
}

void CameraEngine::scanDevices()
{
    const QString fingerprint = V4l2Devices::fingerprint();
    if (fingerprint == m_fingerprint)
        return;
    m_fingerprint = fingerprint;

    const QList<CameraDevice> cameras = V4l2Devices::usbCameras();
    if (cameras == m_cameras && m_pipeline)
        return;

    const CameraDevice current = m_cameraIndex >= 0 ? m_cameras[m_cameraIndex] : CameraDevice();
    const int kept = m_pipeline ? int(cameras.indexOf(current)) : -1;
    if (kept < 0) {
        // Finaliser la vidéo en cours avant d'oublier la caméra débranchée.
        stopPreview();
        m_cameraIndex = -1;
        m_modeIndex = -1;
    } else {
        m_cameraIndex = kept;
    }
    m_cameras = cameras;
    emit camerasChanged();
    emit selectionChanged();
    if (kept >= 0)
        return;
    if (m_cameras.isEmpty())
        setStatus(tr("Plug in your USB endoscope"));
    else
        selectCamera(0);
}

void CameraEngine::selectCamera(int index)
{
    if (index < 0 || index >= m_cameras.size() || (index == m_cameraIndex && m_pipeline))
        return;
    stopPreview();
    m_cameraIndex = index;
    m_modeIndex = V4l2Devices::preferredMode(m_cameras[index].modes);
    emit selectionChanged();
    startPreview();
}

void CameraEngine::selectMode(int index)
{
    if (m_cameraIndex < 0 || index < 0 || index >= m_cameras[m_cameraIndex].modes.size()
        || (index == m_modeIndex && m_pipeline))
        return;
    stopPreview();
    m_modeIndex = index;
    emit selectionChanged();
    startPreview();
}

void CameraEngine::startPreview()
{
    const CameraDevice &camera = m_cameras[m_cameraIndex];
    const VideoMode &mode = camera.modes[m_modeIndex];
    const QString size = QStringLiteral("width=%1,height=%2").arg(mode.size.width()).arg(mode.size.height());

    QString source;
    if (m_demo) {
        source = QStringLiteral("videotestsrc is-live=true ! video/x-raw,format=%1,framerate=30/1,%2")
                     .arg(mode.mjpeg ? QStringLiteral("I420") : QStringLiteral("YUY2"), size);
        if (mode.mjpeg)
            source += QStringLiteral(" ! jpegenc");
    } else {
        source = QStringLiteral("v4l2src name=camera ! ")
            + (mode.mjpeg ? QStringLiteral("image/jpeg,") : QStringLiteral("video/x-raw,format=YUY2,"))
            + size;
    }

    // Le flux MJPEG de la caméra est enregistré tel quel : aucun réencodage, donc
    // une charge minime sur un téléphone sans encodeur vidéo matériel (Librem 5).
    // La vanne reste fermée hors enregistrement.
    const QString description = source
        + QStringLiteral(" ! tee name=t"
                         " t. ! queue max-size-buffers=2 leaky=downstream ! %1 videoconvert"
                         " ! video/x-raw,format=RGBx"
                         " ! appsink name=preview sync=false max-buffers=1 drop=true"
                         " t. ! queue max-size-buffers=30 ! valve name=valve drop=true ! %2"
                         " appsink name=jpeg sync=false async=false")
              .arg(mode.mjpeg ? QStringLiteral("jpegdec max-errors=-1 !") : QString(),
                   mode.mjpeg ? QString() : QStringLiteral("videoconvert ! jpegenc quality=90 !"));

    GError *error = nullptr;
    m_pipeline = gst_parse_launch(description.toUtf8().constData(), &error);
    if (error) {
        const QString message = QString::fromUtf8(error->message);
        qWarning("GStreamer: %s", error->message);
        g_error_free(error);
        if (m_pipeline) {
            gst_object_unref(m_pipeline);
            m_pipeline = nullptr;
        }
        setStatus(tr("Camera error: %1").arg(message));
        return;
    }
    if (GstElement *v4l2 = gst_bin_get_by_name(GST_BIN(m_pipeline), "camera")) {
        g_object_set(v4l2, "device", QFile::encodeName(camera.path).constData(), nullptr);
        gst_object_unref(v4l2);
    }

    GstAppSinkCallbacks callbacks{};
    GstElement *preview = gst_bin_get_by_name(GST_BIN(m_pipeline), "preview");
    callbacks.new_sample = &CameraEngine::onPreviewSample;
    gst_app_sink_set_callbacks(GST_APP_SINK(preview), &callbacks, this, nullptr);
    gst_object_unref(preview);
    GstElement *jpeg = gst_bin_get_by_name(GST_BIN(m_pipeline), "jpeg");
    callbacks.new_sample = &CameraEngine::onJpegSample;
    gst_app_sink_set_callbacks(GST_APP_SINK(jpeg), &callbacks, this, nullptr);
    gst_object_unref(jpeg);

    setStatus(tr("Opening the camera…"));
    m_lastFrame.start();
    m_pollTimer.start(kPollIntervalMs);
    // Un échec publie aussi un message d'erreur, lu par poll().
    gst_element_set_state(m_pipeline, GST_STATE_PLAYING);
}

void CameraEngine::stopPreview()
{
    m_pollTimer.stop();
    stopRecording();
    if (m_pipeline) {
        // Attend la fin des fils de GStreamer : plus aucun rappel ensuite.
        gst_element_set_state(m_pipeline, GST_STATE_NULL);
        gst_object_unref(m_pipeline);
        m_pipeline = nullptr;
    }
    {
        QMutexLocker lock(&m_mutex);
        m_pendingFrame = QImage();
    }
    if (isLive()) {
        m_frame = QImage();
        emit frameChanged();
        emit liveChanged();
    }
    setScreenAwake(false);
}

void CameraEngine::poll()
{
    if (m_recorder) {
        const QString error = pipelineError(m_recorder);
        if (!error.isEmpty()) {
            closeRecorder();
            emit captureFailed(tr("Recording stopped: %1").arg(error));
        } else {
            const int seconds = int(m_recordingClock.elapsed() / 1000);
            if (seconds != m_recordingSeconds) {
                m_recordingSeconds = seconds;
                emit recordingSecondsChanged();
            }
        }
    }
    if (!m_pipeline)
        return;
    const QString error = pipelineError(m_pipeline);
    if (!error.isEmpty()) {
        stopPreview();
        setStatus(tr("Camera error: %1").arg(error));
        // Autorise une nouvelle ouverture au prochain changement de périphérique.
        m_fingerprint.clear();
        return;
    }
    if (m_lastFrame.elapsed() > kNoImageDelayMs)
        setStatus(tr("The camera sends no image. Unplug it, then plug it in again."));
}

GstFlowReturn CameraEngine::onPreviewSample(GstAppSink *sink, gpointer data)
{
    auto *self = static_cast<CameraEngine *>(data);
    GstSample *sample = gst_app_sink_pull_sample(sink);
    if (!sample)
        return GST_FLOW_EOS;

    GstVideoInfo info;
    GstVideoFrame frame;
    if (gst_video_info_from_caps(&info, gst_sample_get_caps(sample))
        && gst_video_frame_map(&frame, &info, gst_sample_get_buffer(sample), GST_MAP_READ)) {
        const QImage image = QImage(static_cast<const uchar *>(GST_VIDEO_FRAME_PLANE_DATA(&frame, 0)),
                                    info.width, info.height,
                                    GST_VIDEO_FRAME_PLANE_STRIDE(&frame, 0), QImage::Format_RGBX8888)
                                 .copy();
        gst_video_frame_unmap(&frame);
        bool notify;
        {
            QMutexLocker lock(&self->m_mutex);
            // Une seule livraison en attente : l'interface prend toujours la plus récente.
            notify = self->m_pendingFrame.isNull();
            self->m_pendingFrame = image;
        }
        if (notify)
            QMetaObject::invokeMethod(self, &CameraEngine::deliverFrame, Qt::QueuedConnection);
    }
    gst_sample_unref(sample);
    return GST_FLOW_OK;
}

void CameraEngine::deliverFrame()
{
    QImage image;
    {
        QMutexLocker lock(&m_mutex);
        image.swap(m_pendingFrame);
    }
    if (image.isNull() || !m_pipeline)
        return;
    const bool wasLive = isLive();
    m_frame = image;
    m_lastFrame.restart();
    setStatus(QString());
    emit frameChanged();
    if (!wasLive) {
        setScreenAwake(true);
        emit liveChanged();
    }
}

GstFlowReturn CameraEngine::onJpegSample(GstAppSink *sink, gpointer data)
{
    auto *self = static_cast<CameraEngine *>(data);
    GstSample *sample = gst_app_sink_pull_sample(sink);
    if (!sample)
        return GST_FLOW_EOS;

    QMutexLocker lock(&self->m_mutex);
    GstBuffer *input = gst_sample_get_buffer(sample);
    if (self->m_recorderSource && GST_BUFFER_PTS_IS_VALID(input)) {
        if (!GST_CLOCK_TIME_IS_VALID(self->m_firstTimestamp)) {
            self->m_firstTimestamp = GST_BUFFER_PTS(input);
            gst_app_src_set_caps(GST_APP_SRC(self->m_recorderSource), gst_sample_get_caps(sample));
        }
        if (GST_BUFFER_PTS(input) >= self->m_firstTimestamp) {
            // Copie complète : la mémoire d'origine appartient au pilote de la caméra.
            GstBuffer *output = gst_buffer_copy_deep(input);
            GST_BUFFER_PTS(output) = GST_BUFFER_PTS(input) - self->m_firstTimestamp;
            GST_BUFFER_DTS(output) = GST_CLOCK_TIME_NONE;
            if (gst_app_src_push_buffer(GST_APP_SRC(self->m_recorderSource), output) == GST_FLOW_OK)
                ++self->m_recordedFrames;
        }
    }
    lock.unlock();
    gst_sample_unref(sample);
    return GST_FLOW_OK;
}

QString CameraEngine::newMediaPath(const QString &extension)
{
    if (!QDir().mkpath(m_mediaDirectory)) {
        emit captureFailed(tr("Cannot write to %1").arg(m_mediaDirectory));
        return {};
    }
    return QStringLiteral("%1/Endoscope_%2.%3")
        .arg(m_mediaDirectory,
             QDateTime::currentDateTime().toString(QStringLiteral("yyyyMMdd_HHmmss_zzz")), extension);
}

bool CameraEngine::takePhoto()
{
    if (!isLive())
        return false;
    const QString path = newMediaPath(QStringLiteral("jpg"));
    if (path.isEmpty())
        return false;
    if (!m_frame.save(path, "JPG", 95)) {
        QFile::remove(path);
        emit captureFailed(tr("Cannot write to %1").arg(m_mediaDirectory));
        return false;
    }
    emit photoSaved(path);
    return true;
}

bool CameraEngine::startRecording()
{
    if (!isLive() || m_recorder)
        return false;
    const QString path = newMediaPath(QStringLiteral("mkv"));
    if (path.isEmpty())
        return false;

    GError *error = nullptr;
    GstElement *recorder = gst_parse_launch(
        "appsrc name=source is-live=true format=time ! queue ! matroskamux ! filesink name=file", &error);
    if (error) {
        emit captureFailed(tr("Recording stopped: %1").arg(QString::fromUtf8(error->message)));
        g_error_free(error);
        if (recorder)
            gst_object_unref(recorder);
        return false;
    }
    GstElement *file = gst_bin_get_by_name(GST_BIN(recorder), "file");
    g_object_set(file, "location", QFile::encodeName(path).constData(), nullptr);
    gst_object_unref(file);
    gst_element_set_state(recorder, GST_STATE_PLAYING);

    m_recorder = recorder;
    m_recordingPath = path;
    m_recordingSeconds = 0;
    m_recordingClock.start();
    {
        QMutexLocker lock(&m_mutex);
        m_firstTimestamp = GST_CLOCK_TIME_NONE;
        m_recordedFrames = 0;
        m_recorderSource = gst_bin_get_by_name(GST_BIN(recorder), "source");
    }
    GstElement *valve = gst_bin_get_by_name(GST_BIN(m_pipeline), "valve");
    g_object_set(valve, "drop", FALSE, nullptr);
    gst_object_unref(valve);
    emit recordingSecondsChanged();
    emit recordingChanged();
    return true;
}

void CameraEngine::stopRecording()
{
    if (!m_recorder)
        return;
    GstElement *source;
    quint64 frames;
    {
        QMutexLocker lock(&m_mutex);
        source = GST_ELEMENT(gst_object_ref(m_recorderSource));
        frames = m_recordedFrames;
    }
    QString failure;
    if (frames > 0) {
        // Laisse le conteneur écrire sa durée et son index avant de fermer.
        gst_app_src_end_of_stream(GST_APP_SRC(source));
        GstBus *bus = gst_element_get_bus(m_recorder);
        GstMessage *message = gst_bus_timed_pop_filtered(
            bus, 5 * GST_SECOND, GstMessageType(GST_MESSAGE_ERROR | GST_MESSAGE_EOS));
        if (!message || GST_MESSAGE_TYPE(message) == GST_MESSAGE_ERROR)
            failure = tr("The video file may be incomplete.");
        if (message)
            gst_message_unref(message);
        gst_object_unref(bus);
    } else {
        failure = tr("No image was recorded.");
    }
    gst_object_unref(source);

    const QString path = m_recordingPath;
    closeRecorder();
    if (frames == 0)
        QFile::remove(path);
    if (failure.isEmpty())
        emit videoSaved(path);
    else
        emit captureFailed(failure);
}

void CameraEngine::closeRecorder()
{
    if (m_pipeline) {
        GstElement *valve = gst_bin_get_by_name(GST_BIN(m_pipeline), "valve");
        g_object_set(valve, "drop", TRUE, nullptr);
        gst_object_unref(valve);
    }
    {
        QMutexLocker lock(&m_mutex);
        gst_object_unref(m_recorderSource);
        m_recorderSource = nullptr;
    }
    gst_element_set_state(m_recorder, GST_STATE_NULL);
    gst_object_unref(m_recorder);
    m_recorder = nullptr;
    emit recordingChanged();
}

void CameraEngine::openMediaFolder()
{
    QDir().mkpath(m_mediaDirectory);
    if (!QDesktopServices::openUrl(QUrl::fromLocalFile(m_mediaDirectory)))
        emit captureFailed(tr("Your files are in %1").arg(m_mediaDirectory));
}

void CameraEngine::setStatus(const QString &status)
{
    if (status == m_status)
        return;
    m_status = status;
    emit statusChanged();
}

// Portail de bureau : même appel sous Phosh, GNOME, Plasma et dans un Flatpak.
void CameraEngine::setScreenAwake(bool awake)
{
    if (awake == m_awake)
        return;
    m_awake = awake;
    QDBusConnection bus = QDBusConnection::sessionBus();
    if (!bus.isConnected())
        return;
    const QString service = QStringLiteral("org.freedesktop.portal.Desktop");
    if (!awake) {
        bus.send(QDBusMessage::createMethodCall(service, m_inhibitHandle,
                                                QStringLiteral("org.freedesktop.portal.Request"),
                                                QStringLiteral("Close")));
        return;
    }
    // Le chemin de la requête est fixé par le portail à partir du nom D-Bus et du jeton.
    static int counter = 0;
    const QString token = QStringLiteral("endoscope%1").arg(++counter);
    QString sender = bus.baseService().mid(1);
    sender.replace(QLatin1Char('.'), QLatin1Char('_'));
    m_inhibitHandle = QStringLiteral("/org/freedesktop/portal/desktop/request/%1/%2").arg(sender, token);
    QDBusMessage call = QDBusMessage::createMethodCall(
        service, QStringLiteral("/org/freedesktop/portal/desktop"),
        QStringLiteral("org.freedesktop.portal.Inhibit"), QStringLiteral("Inhibit"));
    constexpr uint kInhibitIdle = 8;
    call << QString() << kInhibitIdle
         << QVariantMap{{QStringLiteral("handle_token"), token},
                        {QStringLiteral("reason"), tr("Endoscope preview")}};
    bus.send(call);
}
