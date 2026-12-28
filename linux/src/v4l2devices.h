#pragma once

#include <QList>
#include <QSize>
#include <QString>

struct VideoMode {
    bool mjpeg = false;
    QSize size;

    bool operator==(const VideoMode &o) const { return mjpeg == o.mjpeg && size == o.size; }
    QString label() const;
};

struct CameraDevice {
    QString path;
    QString name;
    QList<VideoMode> modes;

    bool operator==(const CameraDevice &o) const
    {
        return path == o.path && name == o.name && modes == o.modes;
    }
};

namespace V4l2Devices {
// Empreinte de /dev/video*, peu coûteuse : elle change au branchement, au
// débranchement et quand udev accorde l'accès à l'utilisateur.
QString fingerprint();
// Caméras USB seulement : les capteurs internes du téléphone sont ignorés.
QList<CameraDevice> usbCameras();
// Indice du mode par défaut : MJPEG, au plus près de 1280 × 720 sans le dépasser.
int preferredMode(const QList<VideoMode> &modes);
}
