package org.jetbrains.skiko.winui

import microsoft.ui.xaml.controls.Grid
import windows.foundation.Rect
import windows.foundation.Size

internal interface WinUISkiaHost {
    val component: FrameworkElement
    val renderHost: FrameworkElement
    val automationPeerCreateCount: Int

    fun bindLayer(layer: WinUISkiaLayer)
}

class WinUISkiaHostPanel : Grid(), WinUISkiaHost {
    override val component: FrameworkElement by lazy { wrapForFocus(this) }

    override val renderHost: FrameworkElement = Grid().apply {
        background = SolidColorBrush(windows.ui.Color())
        isHitTestVisible = true
    }

    internal var automationPeerCreatedCount: Int = 0
        private set

    override val automationPeerCreateCount: Int
        get() = automationPeerCreatedCount

    private var layer: WinUISkiaLayer? = null

    init {
        children.add(renderHost)
    }

    override fun bindLayer(layer: WinUISkiaLayer) {
        check(this.layer == null || this.layer === layer) {
            "WinUISkiaHostPanel is already bound to another WinUISkiaLayer."
        }
        this.layer = layer
    }

    override fun onCreateAutomationPeer(): AutomationPeer? {
        automationPeerCreatedCount += 1
        return layer?.accessibilityPeer() ?: super.onCreateAutomationPeer()
    }

    override fun measureOverride(availableSize: Size): Size {
        renderHost.measure(availableSize)
        return availableSize
    }

    override fun arrangeOverride(finalSize: Size): Size {
        renderHost.arrange(Rect(0f, 0f, finalSize.width, finalSize.height))
        return finalSize
    }
}

internal expect fun createWinUISkiaHost(): WinUISkiaHost
