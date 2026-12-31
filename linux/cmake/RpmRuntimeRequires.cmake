# Paquets RPM installés qui fournissent les greffons Qt, QML et GStreamer utilisés.
function(rpm_runtime_requires result)
    pkg_get_variable(gst_plugins gstreamer-1.0 pluginsdir)
    get_target_property(qmake Qt6::qmake IMPORTED_LOCATION)
    foreach(kind PLUGINS QML)
        execute_process(COMMAND ${qmake} -query QT_INSTALL_${kind}
            OUTPUT_VARIABLE qt_${kind} OUTPUT_STRIP_TRAILING_WHITESPACE COMMAND_ERROR_IS_FATAL ANY)
    endforeach()

    # Le greffon Wayland s'appelle libqwayland.so ou libqwayland-*.so selon la version de Qt.
    file(GLOB wayland "${qt_PLUGINS}/platforms/libqwayland*.so")
    if(NOT wayland)
        message(FATAL_ERROR "Greffon Wayland de Qt introuvable dans ${qt_PLUGINS}/platforms")
    endif()
    # openSUSE range à part la gestion des fenêtres et l'accès au GPU sous Wayland :
    # sans la première, l'application ne démarre pas.
    set(files ${wayland} "${qt_PLUGINS}/wayland-shell-integration/libxdg-shell.so")
    file(GLOB wayland_egl "${qt_PLUGINS}/wayland-graphics-integration-client/libqt-plugin-wayland-egl.so")
    if(NOT wayland_egl)
        message(WARNING "Greffon EGL de Wayland introuvable : l'affichage serait sans GPU")
    endif()
    list(APPEND files ${wayland_egl})
    foreach(module QtQuick QtQuick/Controls QtQuick/Controls/Basic QtQuick/Layouts QtQuick/Templates QtQuick/Window)
        list(APPEND files "${qt_QML}/${module}/qmldir")
    endforeach()
    foreach(plugin app coreelements videoconvertscale video4linux2 jpeg matroska)
        list(APPEND files "${gst_plugins}/libgst${plugin}.so")
    endforeach()

    set(packages)
    foreach(file ${files})
        execute_process(COMMAND rpm -qf --queryformat "%{NAME}" "${file}"
            OUTPUT_VARIABLE package RESULT_VARIABLE status)
        if(NOT status EQUAL 0)
            message(FATAL_ERROR "Aucun paquet installé ne fournit ${file}")
        endif()
        list(APPEND packages "${package}")
    endforeach()
    list(REMOVE_DUPLICATES packages)
    list(JOIN packages ", " packages)
    message(STATUS "Dépendances d'exécution : ${packages}")
    set(${result} "${packages}" PARENT_SCOPE)
endfunction()
