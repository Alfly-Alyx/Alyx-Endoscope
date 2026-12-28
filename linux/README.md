# Endoscope for mobile Linux

A Qt 6 prototype of Endoscope for Linux phones: live preview, photos and videos from a USB endoscope or any other UVC camera. The reference device is the Librem 5. It also runs on a Linux PC.

It does not yet have the Android features beyond capture: output formats, fisheye correction, comments, date stamps and gallery.

## Packages

Native packages use the Qt and GStreamer supplied by each distribution.

| Package | Distributions |
|---|---|
| `.deb` | PureOS Crimson and Dawn, Mobian, Debian 12 and 13 |
| `.rpm` (Fedora) | Fedora |
| `.rpm` (openSUSE) | openSUSE Tumbleweed |

The `Linux packages` GitHub Actions workflow builds them for arm64 and x86_64, installs each one in a clean container and runs it with a simulated camera. PureOS and Mobian themselves are not tested: their Debian base is.

```sh
sudo apt install ./alyx-endoscope_*_arm64.deb                        # PureOS, Mobian
sudo dnf install ./alyx-endoscope-*.aarch64.rpm                      # Fedora
sudo zypper install --allow-unsigned-rpm ./alyx-endoscope-*.aarch64.rpm   # openSUSE
```

## Use

Photos (`.jpg`) and videos (`.mkv`, without audio) are saved in `Pictures/Endoscope`. MJPEG video is stored as sent by the camera, without re-encoding.

- `alyx-endoscope --demo` uses a simulated camera.
- `alyx-endoscope --diagnostic` lists the camera and its modes, takes one photo and a two-second video, then quits.

## Build

Qt 6.4 and GStreamer 1.22 or later are required. The workflow lists the build packages for each distribution.

```sh
cmake -S linux -B build -G Ninja
cmake --build build
ctest --test-dir build --output-on-failure
cd build && cpack
```
