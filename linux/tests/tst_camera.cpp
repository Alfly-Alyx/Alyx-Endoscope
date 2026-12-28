#include "cameraengine.h"

#include <QSignalSpy>
#include <QTemporaryDir>
#include <QTest>

#include <gst/pbutils/pbutils.h>

class CameraTest : public QObject
{
    Q_OBJECT

private slots:
    void initTestCase() { gst_init(nullptr, nullptr); }

    void prefersMjpeg720p()
    {
        const QList<VideoMode> modes{{false, {1280, 720}}, {true, {1920, 1080}}, {true, {640, 480}},
                                     {true, {1280, 720}}};
        QCOMPARE(V4l2Devices::preferredMode(modes), 3);
    }

    void handlesUnusualModes()
    {
        QCOMPARE(V4l2Devices::preferredMode({}), -1);
        // Rien sous la limite : le plus petit.
        QCOMPARE(V4l2Devices::preferredMode({{true, {2592, 1944}}, {true, {1600, 1200}}}), 1);
        // YUYV seul : au plus 640 × 480.
        QCOMPARE(V4l2Devices::preferredMode({{false, {1280, 720}}, {false, {640, 480}}, {false, {320, 240}}}), 1);
    }

    void capturesPhotoAndVideo_data()
    {
        QTest::addColumn<int>("mode");
        QTest::addColumn<QSize>("size");
        QTest::newRow("mjpeg") << 0 << QSize(1280, 720);
        QTest::newRow("yuyv") << 2 << QSize(640, 480);
    }

    void capturesPhotoAndVideo()
    {
        QFETCH(int, mode);
        QFETCH(QSize, size);
        QTemporaryDir directory;
        CameraEngine engine(directory.path(), true);
        QSignalSpy photo(&engine, &CameraEngine::photoSaved);
        QSignalSpy video(&engine, &CameraEngine::videoSaved);
        engine.start();
        engine.selectMode(mode);
        QTRY_VERIFY_WITH_TIMEOUT(engine.isLive(), 10000);

        QVERIFY(engine.takePhoto());
        QCOMPARE(QImage(photo[0][0].toString()).size(), size);

        QVERIFY(engine.startRecording());
        QTest::qWait(2000);
        engine.stopRecording();
        QCOMPARE(video.size(), 1);
        checkVideo(video[0][0].toString(), size);

        // Une seconde vidéo dans la même session, close par le débranchement.
        QTest::qWait(50);
        QVERIFY(engine.startRecording());
        QTest::qWait(1500);
        engine.selectMode(1);
        QCOMPARE(video.size(), 2);
        checkVideo(video[1][0].toString(), size);
    }

private:
    static void checkVideo(const QString &path, const QSize &size)
    {
        GstDiscoverer *discoverer = gst_discoverer_new(10 * GST_SECOND, nullptr);
        GstDiscovererInfo *info = gst_discoverer_discover_uri(
            discoverer, QUrl::fromLocalFile(path).toEncoded().constData(), nullptr);
        QVERIFY(info);
        QCOMPARE(gst_discoverer_info_get_result(info), GST_DISCOVERER_OK);
        const double seconds = double(gst_discoverer_info_get_duration(info)) / GST_SECOND;
        QVERIFY2(seconds > 0.8 && seconds < 3.5, qPrintable(QString::number(seconds)));
        GList *streams = gst_discoverer_info_get_video_streams(info);
        QVERIFY(streams);
        auto *stream = GST_DISCOVERER_VIDEO_INFO(streams->data);
        QCOMPARE(QSize(int(gst_discoverer_video_info_get_width(stream)),
                       int(gst_discoverer_video_info_get_height(stream))), size);
        gst_discoverer_stream_info_list_free(streams);
        gst_discoverer_info_unref(info);
        g_object_unref(discoverer);
    }
};

QTEST_MAIN(CameraTest)
#include "tst_camera.moc"
