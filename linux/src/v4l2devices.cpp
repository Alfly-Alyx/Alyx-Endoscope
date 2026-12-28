#include "v4l2devices.h"

#include <QDir>
#include <QFile>

#include <algorithm>
#include <cerrno>
#include <cstring>
#include <fcntl.h>
#include <linux/videodev2.h>
#include <sys/ioctl.h>
#include <sys/stat.h>
#include <unistd.h>

namespace {

int xioctl(int fd, unsigned long request, void *arg)
{
    int result;
    do {
        result = ioctl(fd, request, arg);
    } while (result == -1 && errno == EINTR);
    return result;
}

QStringList videoNodes()
{
    QStringList nodes = QDir(QStringLiteral("/dev"))
                            .entryList({QStringLiteral("video*")}, QDir::System | QDir::Files);
    // /dev/video10 doit passer après /dev/video2.
    std::sort(nodes.begin(), nodes.end(), [](const QString &a, const QString &b) {
        return a.size() != b.size() ? a.size() < b.size() : a < b;
    });
    return nodes;
}

void addMode(QList<VideoMode> &modes, bool mjpeg, quint32 width, quint32 height)
{
    const VideoMode mode{mjpeg, QSize(int(width), int(height))};
    if (width > 0 && height > 0 && !modes.contains(mode))
        modes.append(mode);
}

QList<VideoMode> readModes(int fd)
{
    QList<VideoMode> modes;
    v4l2_fmtdesc format{};
    format.type = V4L2_BUF_TYPE_VIDEO_CAPTURE;
    for (; xioctl(fd, VIDIOC_ENUM_FMT, &format) == 0; ++format.index) {
        const bool mjpeg = format.pixelformat == V4L2_PIX_FMT_MJPEG
            || format.pixelformat == V4L2_PIX_FMT_JPEG;
        if (!mjpeg && format.pixelformat != V4L2_PIX_FMT_YUYV)
            continue;
        v4l2_frmsizeenum frame{};
        frame.pixel_format = format.pixelformat;
        for (; xioctl(fd, VIDIOC_ENUM_FRAMESIZES, &frame) == 0; ++frame.index) {
            if (frame.type != V4L2_FRMSIZE_TYPE_DISCRETE) {
                addMode(modes, mjpeg, frame.stepwise.max_width, frame.stepwise.max_height);
                break;
            }
            addMode(modes, mjpeg, frame.discrete.width, frame.discrete.height);
        }
    }
    return modes;
}

} // namespace

QString VideoMode::label() const
{
    return QStringLiteral("%1 × %2 %3")
        .arg(size.width())
        .arg(size.height())
        .arg(mjpeg ? QStringLiteral("MJPEG") : QStringLiteral("YUYV"));
}

QString V4l2Devices::fingerprint()
{
    QString result;
    for (const QString &node : videoNodes()) {
        struct stat info{};
        if (stat(QFile::encodeName(QStringLiteral("/dev/") + node).constData(), &info) == 0)
            result += QStringLiteral("%1:%2.%3;")
                          .arg(node)
                          .arg(qint64(info.st_ctim.tv_sec))
                          .arg(qint64(info.st_ctim.tv_nsec));
    }
    return result;
}

QList<CameraDevice> V4l2Devices::usbCameras()
{
    QList<CameraDevice> cameras;
    for (const QString &node : videoNodes()) {
        const QString path = QStringLiteral("/dev/") + node;
        const int fd = open(QFile::encodeName(path).constData(), O_RDWR | O_NONBLOCK | O_CLOEXEC);
        if (fd < 0) {
            qWarning("%s: %s", qPrintable(path), strerror(errno));
            continue;
        }
        v4l2_capability capability{};
        if (xioctl(fd, VIDIOC_QUERYCAP, &capability) == 0) {
            const quint32 caps = capability.capabilities & V4L2_CAP_DEVICE_CAPS
                ? capability.device_caps
                : capability.capabilities;
            const QByteArray bus(reinterpret_cast<const char *>(capability.bus_info));
            // Une caméra UVC expose aussi un nœud de métadonnées, sans capture vidéo.
            if ((caps & V4L2_CAP_VIDEO_CAPTURE) && bus.startsWith("usb-")) {
                CameraDevice camera;
                camera.path = path;
                camera.name = QString::fromUtf8(reinterpret_cast<const char *>(capability.card));
                camera.modes = readModes(fd);
                if (!camera.modes.isEmpty())
                    cameras.append(camera);
            }
        }
        close(fd);
    }
    return cameras;
}

int V4l2Devices::preferredMode(const QList<VideoMode> &modes)
{
    // Le YUYV n'est pas compressé : au-delà de 640 × 480, l'USB 2 limite la cadence.
    const auto score = [](const VideoMode &mode) {
        const QSize limit = mode.mjpeg ? QSize(1280, 720) : QSize(640, 480);
        const int area = mode.size.width() * mode.size.height();
        const bool fits = mode.size.width() <= limit.width() && mode.size.height() <= limit.height();
        return std::make_pair((fits ? 2 : 0) + (mode.mjpeg ? 1 : 0), fits ? area : -area);
    };
    int best = -1;
    for (int i = 0; i < modes.size(); ++i) {
        if (best < 0 || score(modes[i]) > score(modes[best]))
            best = i;
    }
    return best;
}
