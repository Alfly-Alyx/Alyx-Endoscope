#pragma once

#include "v4l2devices.h"

#include <QElapsedTimer>
#include <QImage>
#include <QMutex>
#include <QObject>
#include <QStringList>
#include <QTimer>

#include <gst/app/gstappsink.h>
#include <gst/gst.h>

class CameraEngine : public QObject
{
    Q_OBJECT
    Q_PROPERTY(QStringList cameraNames READ cameraNames NOTIFY camerasChanged)
    Q_PROPERTY(QStringList modeNames READ modeNames NOTIFY selectionChanged)
    Q_PROPERTY(int cameraIndex READ cameraIndex NOTIFY selectionChanged)
    Q_PROPERTY(int modeIndex READ modeIndex NOTIFY selectionChanged)
    Q_PROPERTY(bool live READ isLive NOTIFY liveChanged)
    Q_PROPERTY(bool recording READ isRecording NOTIFY recordingChanged)
    Q_PROPERTY(int recordingSeconds READ recordingSeconds NOTIFY recordingSecondsChanged)
    Q_PROPERTY(QString status READ status NOTIFY statusChanged)
    Q_PROPERTY(QImage frame READ frame NOTIFY frameChanged)

public:
    explicit CameraEngine(const QString &mediaDirectory, bool demo = false, QObject *parent = nullptr);
    ~CameraEngine() override;

    static QString defaultMediaDirectory();

    void start();

    QStringList cameraNames() const;
    QStringList modeNames() const;
    int cameraIndex() const { return m_cameraIndex; }
    int modeIndex() const { return m_modeIndex; }
    bool isLive() const { return !m_frame.isNull(); }
    bool isRecording() const { return m_recorder != nullptr; }
    int recordingSeconds() const { return m_recordingSeconds; }
    QString status() const { return m_status; }
    QImage frame() const { return m_frame; }

    Q_INVOKABLE void selectCamera(int index);
    Q_INVOKABLE void selectMode(int index);
    Q_INVOKABLE bool takePhoto();
    Q_INVOKABLE bool startRecording();
    Q_INVOKABLE void stopRecording();
    Q_INVOKABLE void openMediaFolder();

signals:
    void camerasChanged();
    void selectionChanged();
    void liveChanged();
    void recordingChanged();
    void recordingSecondsChanged();
    void statusChanged();
    void frameChanged();
    void photoSaved(const QString &path);
    void videoSaved(const QString &path);
    void captureFailed(const QString &message);

private:
    void scanDevices();
    void startPreview();
    void stopPreview();
    void poll();
    void deliverFrame();
    void setStatus(const QString &status);
    void setScreenAwake(bool awake);
    void closeRecorder();
    QString newMediaPath(const QString &extension);

    static GstFlowReturn onPreviewSample(GstAppSink *sink, gpointer self);
    static GstFlowReturn onJpegSample(GstAppSink *sink, gpointer self);

    const QString m_mediaDirectory;
    const bool m_demo;
    QString m_fingerprint;
    QList<CameraDevice> m_cameras;
    int m_cameraIndex = -1;
    int m_modeIndex = -1;
    QString m_status;
    QImage m_frame;
    QString m_inhibitHandle;
    bool m_awake = false;

    GstElement *m_pipeline = nullptr;
    QTimer m_scanTimer;
    QTimer m_pollTimer;
    QElapsedTimer m_lastFrame;

    // Partagés avec les fils de GStreamer.
    QMutex m_mutex;
    QImage m_pendingFrame;
    GstElement *m_recorderSource = nullptr;
    GstClockTime m_firstTimestamp = GST_CLOCK_TIME_NONE;
    quint64 m_recordedFrames = 0;

    GstElement *m_recorder = nullptr;
    QString m_recordingPath;
    QElapsedTimer m_recordingClock;
    int m_recordingSeconds = 0;
};
