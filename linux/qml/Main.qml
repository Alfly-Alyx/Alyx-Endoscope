import QtQuick
import QtQuick.Controls
import QtQuick.Layouts
import Endoscope 1.0

ApplicationWindow {
    id: window

    readonly property color accent: "#0096AA"
    readonly property color danger: "#D32F2F"
    readonly property bool landscape: width > height

    width: 360
    height: 680
    visible: true
    title: "Endoscope"
    color: "#101417"
    palette.window: "#1B2227"
    palette.windowText: "white"
    palette.button: "#1B2227"
    palette.buttonText: "white"
    palette.base: "#1B2227"
    palette.text: "white"
    palette.light: "#2C373E"
    palette.midlight: "#2C373E"
    palette.mid: "#3A474F"
    palette.dark: "white"
    palette.highlight: accent
    palette.highlightedText: "white"

    function showMessage(text) {
        message.text = text
        messageTimer.restart()
    }

    function duration(seconds) {
        const pad = n => (n < 10 ? "0" : "") + n
        return pad(Math.floor(seconds / 60)) + ":" + pad(seconds % 60)
    }

    Connections {
        target: camera
        function onPhotoSaved() { flash.restart(); window.showMessage(qsTr("Photo saved")) }
        function onVideoSaved() { window.showMessage(qsTr("Video saved")) }
        function onCaptureFailed(message) { window.showMessage(message) }
    }

    GridLayout {
        anchors.fill: parent
        columns: window.landscape ? 2 : 1
        rowSpacing: 0
        columnSpacing: 0

        Item {
            Layout.fillWidth: true
            Layout.fillHeight: true

            FrameView {
                anchors.fill: parent
                frame: camera.frame
            }

            Rectangle {
                id: flashOverlay
                anchors.fill: parent
                color: "white"
                opacity: 0
                NumberAnimation on opacity {
                    id: flash
                    running: false
                    from: 0.7
                    to: 0
                    duration: 250
                }
            }

            Label {
                anchors.centerIn: parent
                width: parent.width - 48
                visible: text.length > 0
                text: camera.status
                color: "white"
                font.pixelSize: 18
                horizontalAlignment: Text.AlignHCenter
                wrapMode: Text.Wrap
            }

            Rectangle {
                anchors { top: parent.top; horizontalCenter: parent.horizontalCenter; topMargin: 12 }
                width: recordingLabel.implicitWidth + 24
                height: 32
                radius: 16
                color: window.danger
                visible: camera.recording
                Label {
                    id: recordingLabel
                    anchors.centerIn: parent
                    text: "● " + window.duration(camera.recordingSeconds)
                    color: "white"
                }
            }

            Rectangle {
                anchors { bottom: parent.bottom; horizontalCenter: parent.horizontalCenter; bottomMargin: 12 }
                width: Math.min(parent.width - 24, message.implicitWidth + 24)
                height: message.implicitHeight + 16
                radius: 8
                color: "#CC1B2227"
                visible: messageTimer.running
                Label {
                    id: message
                    anchors { fill: parent; margins: 8 }
                    color: "white"
                    horizontalAlignment: Text.AlignHCenter
                    wrapMode: Text.Wrap
                }
                Timer { id: messageTimer; interval: 4000 }
            }
        }

        Pane {
            Layout.fillWidth: !window.landscape
            Layout.fillHeight: window.landscape
            Layout.preferredWidth: window.landscape ? 240 : -1

            ColumnLayout {
                anchors { left: parent.left; right: parent.right; verticalCenter: parent.verticalCenter }
                spacing: 12

                Selector {
                    visible: count > 1
                    enabled: !camera.recording
                    model: camera.cameraNames
                    currentIndex: camera.cameraIndex
                    onActivated: index => camera.selectCamera(index)
                    Accessible.name: qsTr("Camera")
                }

                Selector {
                    id: modeBox
                    enabled: count > 0 && !camera.recording
                    model: camera.modeNames
                    displayText: count > 0 ? currentText : qsTr("No camera")
                    onActivated: index => camera.selectMode(index)
                    Accessible.name: qsTr("Resolution")
                    // Changer le modèle remet l'indice à zéro : le rétablir à chaque sélection.
                    function sync() { currentIndex = camera.modeIndex }
                    onModelChanged: sync()
                    Component.onCompleted: sync()
                    Connections {
                        target: camera
                        function onSelectionChanged() { modeBox.sync() }
                    }
                }

                RowLayout {
                    Layout.fillWidth: true
                    spacing: 8

                    ActionButton {
                        text: qsTr("Photo")
                        fill: window.accent
                        enabled: camera.live
                        onClicked: camera.takePhoto()
                    }
                    ActionButton {
                        text: camera.recording ? qsTr("Stop") : qsTr("Video")
                        fill: window.danger
                        enabled: camera.live || camera.recording
                        onClicked: camera.recording ? camera.stopRecording() : camera.startRecording()
                    }
                    ActionButton {
                        text: qsTr("Folder")
                        fill: "#3A474F"
                        onClicked: camera.openMediaFolder()
                    }
                }
            }
        }
    }

    component Selector: ComboBox {
        Layout.fillWidth: true
        Layout.preferredHeight: 44
    }

    component ActionButton: Button {
        id: button
        property color fill
        Layout.fillWidth: true
        Layout.preferredWidth: 1
        Layout.preferredHeight: 60
        font.pixelSize: 16
        background: Rectangle {
            radius: 12
            color: button.down ? Qt.darker(button.fill, 1.3) : button.fill
            opacity: button.enabled ? 1 : 0.35
        }
        contentItem: Label {
            text: button.text
            font: button.font
            color: "white"
            opacity: button.enabled ? 1 : 0.5
            horizontalAlignment: Text.AlignHCenter
            verticalAlignment: Text.AlignVCenter
        }
    }
}
