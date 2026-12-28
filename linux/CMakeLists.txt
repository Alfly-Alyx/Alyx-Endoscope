cmake_minimum_required(VERSION 3.22)
project(alyx-endoscope VERSION 0.1.0 LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
if(NOT CMAKE_BUILD_TYPE)
    set(CMAKE_BUILD_TYPE RelWithDebInfo)
endif()

include(GNUInstallDirs)
include(CTest)
# Qt 6.4 : version fournie par Debian 12, base de PureOS Crimson.
find_package(Qt6 6.4 REQUIRED COMPONENTS Core Gui Qml Quick QuickControls2 DBus LinguistTools)
find_package(PkgConfig REQUIRED)
pkg_check_modules(GST REQUIRED IMPORTED_TARGET gstreamer-1.0 gstreamer-app-1.0 gstreamer-video-1.0)

set(CMAKE_AUTOMOC ON)
set(CMAKE_AUTORCC ON)

add_library(endoscope-core STATIC
    src/v4l2devices.cpp src/v4l2devices.h
    src/cameraengine.cpp src/cameraengine.h
    src/frameview.cpp src/frameview.h)
target_include_directories(endoscope-core PUBLIC src)
target_compile_options(endoscope-core PRIVATE -Wall -Wextra)
target_link_libraries(endoscope-core PUBLIC Qt6::Core Qt6::Gui Qt6::Quick Qt6::DBus PkgConfig::GST)

add_executable(alyx-endoscope src/main.cpp qml/resources.qrc)
target_compile_definitions(alyx-endoscope PRIVATE APP_VERSION="${PROJECT_VERSION}")
target_link_libraries(alyx-endoscope PRIVATE endoscope-core Qt6::Qml Qt6::QuickControls2)
qt_add_translations(alyx-endoscope TS_FILES i18n/endoscope_fr.ts
    SOURCES src/main.cpp src/cameraengine.cpp qml/Main.qml)

set(APP_ID io.github.alfly_alyx.endoscope)
install(TARGETS alyx-endoscope RUNTIME DESTINATION ${CMAKE_INSTALL_BINDIR})
install(FILES data/${APP_ID}.desktop DESTINATION ${CMAKE_INSTALL_DATADIR}/applications)
install(FILES data/${APP_ID}.metainfo.xml DESTINATION ${CMAKE_INSTALL_DATADIR}/metainfo)
foreach(size 128 512)
    install(FILES data/icon-${size}.png RENAME ${APP_ID}.png
        DESTINATION ${CMAKE_INSTALL_DATADIR}/icons/hicolor/${size}x${size}/apps)
endforeach()

if(BUILD_TESTING)
    find_package(Qt6 6.4 REQUIRED COMPONENTS Test)
    pkg_check_modules(GST_PBUTILS REQUIRED IMPORTED_TARGET gstreamer-pbutils-1.0)
    add_executable(tst_camera tests/tst_camera.cpp)
    target_link_libraries(tst_camera PRIVATE endoscope-core Qt6::Test PkgConfig::GST_PBUTILS)
    add_test(NAME camera COMMAND tst_camera)
    set_tests_properties(camera PROPERTIES ENVIRONMENT "QT_QPA_PLATFORM=offscreen")
endif()

set(CPACK_PACKAGE_CONTACT "Alfly-Alyx <175247362+Alfly-Alyx@users.noreply.github.com>")
set(CPACK_PACKAGE_DESCRIPTION_SUMMARY "Photo and video capture for USB endoscopes")
set(CPACK_PACKAGING_INSTALL_PREFIX /usr)
set(CPACK_STRIP_FILES ON)
if(EXISTS /etc/debian_version)
    set(CPACK_GENERATOR DEB)
    set(CPACK_DEBIAN_FILE_NAME DEB-DEFAULT)
    set(CPACK_DEBIAN_PACKAGE_SECTION video)
    set(CPACK_DEBIAN_PACKAGE_HOMEPAGE "https://github.com/Alfly-Alyx/Alyx-Endoscope")
    set(CPACK_DEBIAN_PACKAGE_SHLIBDEPS ON)
    # Modules chargés à l'exécution, invisibles pour dpkg-shlibdeps.
    set(CPACK_DEBIAN_PACKAGE_DEPENDS "gstreamer1.0-plugins-base, gstreamer1.0-plugins-good, qt6-wayland, qml6-module-qtqml-workerscript, qml6-module-qtquick, qml6-module-qtquick-controls, qml6-module-qtquick-layouts, qml6-module-qtquick-templates, qml6-module-qtquick-window")
else()
    set(CPACK_GENERATOR RPM)
    set(CPACK_RPM_FILE_NAME RPM-DEFAULT)
    set(CPACK_RPM_PACKAGE_RELEASE_DIST ON)
    set(CPACK_RPM_PACKAGE_LICENSE "Apache-2.0")
    set(CPACK_RPM_PACKAGE_URL "https://github.com/Alfly-Alyx/Alyx-Endoscope")
    # Les noms de paquets diffèrent entre Fedora et openSUSE : on cherche ceux qui
    # fournissent les modules chargés à l'exécution, invisibles pour rpmbuild.
    include(cmake/RpmRuntimeRequires.cmake)
    rpm_runtime_requires(CPACK_RPM_PACKAGE_REQUIRES)
endif()
include(CPack)
