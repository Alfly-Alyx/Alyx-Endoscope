#include "cameraengine.h"
#include "frameview.h"

#include <QCommandLineParser>
#include <QGuiApplication>
#include <QIcon>
#include <QKeyEvent>
#include <QLocale>
#include <QQmlApplicationEngine>
#include <QQmlContext>
#include <QQuickStyle>
#include <QQuickWindow>
#include <QTextStream>
#include <QTranslator>

namespace {

// Bouton du manche : le pilote UVC le présente comme une touche « appareil photo ».
class CaptureButtonFilter : public QObject
{
public:
    CaptureButtonFilter(CameraEngine *engine, QObject *parent) : QObject(parent), m_engine(engine) {}

protected:
    bool eventFilter(QObject *watched, QEvent *event) override
    {
        if (event->type() == QEvent::KeyPress) {
            auto *key = static_cast<QKeyEvent *>(event);
            if (key->key() == Qt::Key_Camera || key->key() == Qt::Key_WebCam) {
                if (!key->isAutoRepeat())
                    m_engine->takePhoto();
                return true;
            }
        }
        return QObject::eventFilter(watched, event);
    }

private:
    CameraEngine *m_engine;
};

// Essai sans interface : liste la caméra, prend une photo et deux secondes de vidéo.
int runDiagnostic(QGuiApplication &app, CameraEngine &engine)
{
    QTextStream out(stdout);
    int photos = 0;
    int videos = 0;
    QObject::connect(&engine, &CameraEngine::statusChanged, &app, [&] {
        if (!engine.status().isEmpty())
            out << engine.status() << Qt::endl;
    });
    QObject::connect(&engine, &CameraEngine::captureFailed, &app,
                     [&](const QString &message) { out << message << Qt::endl; });
    QObject::connect(&engine, &CameraEngine::photoSaved, &app, [&](const QString &path) {
        ++photos;
        out << path << Qt::endl;
    });
    QObject::connect(&engine, &CameraEngine::videoSaved, &app, [&](const QString &path) {
        ++videos;
        out << path << Qt::endl;
    });
    QObject::connect(&engine, &CameraEngine::liveChanged, &app, [&] {
        if (!engine.isLive())
            return;
        out << engine.cameraNames().value(engine.cameraIndex()) << ": "
            << engine.modeNames().join(QStringLiteral(", ")) << Qt::endl;
        engine.takePhoto();
        engine.startRecording();
        QTimer::singleShot(2000, &app, [&] {
            engine.stopRecording();
            app.exit(photos == 1 && videos == 1 ? 0 : 1);
        });
    });
    QTimer::singleShot(15000, &app, [&] { app.exit(2); });
    engine.start();
    return app.exec();
}

} // namespace

int main(int argc, char *argv[])
{
    // Sous Phosh et GNOME, Qt 6.4 choisit XWayland par défaut, flou sur un écran à l'échelle 2.
    if (!qEnvironmentVariableIsSet("QT_QPA_PLATFORM") && qEnvironmentVariableIsSet("WAYLAND_DISPLAY"))
        qputenv("QT_QPA_PLATFORM", "wayland;xcb");

    QGuiApplication app(argc, argv);
    app.setApplicationName(QStringLiteral("alyx-endoscope"));
    app.setApplicationDisplayName(QStringLiteral("Endoscope"));
    app.setApplicationVersion(QStringLiteral(APP_VERSION));
    app.setDesktopFileName(QStringLiteral("io.github.alfly_alyx.endoscope"));
    app.setWindowIcon(QIcon::fromTheme(QStringLiteral("io.github.alfly_alyx.endoscope")));

    QTranslator translator;
    if (translator.load(QLocale(), QStringLiteral("endoscope"), QStringLiteral("_"), QStringLiteral(":/i18n")))
        app.installTranslator(&translator);

    QCommandLineParser parser;
    parser.addHelpOption();
    parser.addVersionOption();
    const QCommandLineOption demo(QStringLiteral("demo"),
                                  QCoreApplication::translate("main", "Use a simulated camera."));
    const QCommandLineOption diagnostic(
        QStringLiteral("diagnostic"),
        QCoreApplication::translate("main", "Take one photo and a two-second video without a window, then quit."));
    parser.addOptions({demo, diagnostic});
    parser.process(app);

    gst_init(nullptr, nullptr);
    CameraEngine engine(CameraEngine::defaultMediaDirectory(), parser.isSet(demo));
    if (parser.isSet(diagnostic))
        return runDiagnostic(app, engine);

    QQuickStyle::setStyle(QStringLiteral("Basic"));
    qmlRegisterType<FrameView>("Endoscope", 1, 0, "FrameView");
    QQmlApplicationEngine qml;
    qml.rootContext()->setContextProperty(QStringLiteral("camera"), &engine);
    qml.load(QUrl(QStringLiteral("qrc:/Main.qml")));
    if (qml.rootObjects().isEmpty())
        return 1;
    qml.rootObjects().constFirst()->installEventFilter(new CaptureButtonFilter(&engine, &app));
    engine.start();
    return app.exec();
}
