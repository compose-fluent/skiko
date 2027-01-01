package skia.uwp

import org.jetbrains.skia.*
import org.jetbrains.skiko.SkikoRenderDelegate
import org.jetbrains.skiko.winui.WinUIInputHandler
import org.jetbrains.skiko.winui.WinUIKeyEvent
import org.jetbrains.skiko.winui.WinUISkiaLayer
import org.jetbrains.skiko.winui.WinUISkiaLayerRenderDelegate
import windows.applicationmodel.activation.LaunchActivatedEventArgs
import windows.ui.xaml.Application
import windows.ui.xaml.Window

class UWPApplication : Application() {
    private val layer = WinUISkiaLayer()
    override fun onLaunched(args: LaunchActivatedEventArgs?) {
        val window = checkNotNull(Window.current)
        layer.renderDelegate = WinUISkiaLayerRenderDelegate(layer, Scene())
        layer.inputHandler = object : WinUIInputHandler {
            override fun onKeyEvent(event: WinUIKeyEvent): Boolean {
                if (!event.pressed || event.keyCode != 0x1B) return false // Escape
                layer.close()
                exit()
                return true
            }
        }
        layer.attachTo(window)
        window.activate()
        layer.requestFocus()
        layer.needRender(throttledToVsync = false)
        layer.startFrameScheduler()
    }
}

private class Scene : SkikoRenderDelegate {
    private val paint = Paint().apply { isAntiAlias = true }
    private val font = Font(FontMgr.default.matchFamilyStyle("Segoe UI", FontStyle.NORMAL), 28f)
    override fun onRender(canvas: Canvas, width: Int, height: Int, nanoTime: Long) {
        canvas.clear(0xff10243a.toInt())
        paint.color = 0xff4bd4bc.toInt()
        val radius = minOf(width, height) * .23f
        canvas.drawCircle(width / 2f, height / 2f, radius, paint)
        paint.color = 0xffffbc54.toInt()
        canvas.drawCircle(width / 2f + radius * kotlin.math.sin(nanoTime / 1e9).toFloat(),
            height / 2f, radius * .35f, paint)
        paint.color = Color.WHITE
        canvas.drawString("Skia UWP   /   $width x $height", 30f, 48f, font, paint)
    }
}
