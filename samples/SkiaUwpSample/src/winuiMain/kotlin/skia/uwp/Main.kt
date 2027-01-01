package skia.uwp

import windows.ui.xaml.Application

private var app: UWPApplication? = null

fun main() {
    Application.start { app = UWPApplication() }
}
