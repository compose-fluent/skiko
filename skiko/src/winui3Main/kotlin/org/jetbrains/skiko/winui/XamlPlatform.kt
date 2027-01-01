package org.jetbrains.skiko.winui

// Bind the shared layer to one XAML framework per library.
internal typealias DispatcherQueue = microsoft.ui.dispatching.DispatcherQueue
internal typealias DispatcherQueueHandler = microsoft.ui.dispatching.DispatcherQueueHandler
internal typealias DispatcherQueueTimer = microsoft.ui.dispatching.DispatcherQueueTimer
internal typealias PointerDeviceType = microsoft.ui.input.PointerDeviceType
internal typealias PointerPoint = microsoft.ui.input.PointerPoint
internal typealias PointerPointProperties = microsoft.ui.input.PointerPointProperties
internal typealias PointerUpdateKind = microsoft.ui.input.PointerUpdateKind
internal typealias FocusState = microsoft.ui.xaml.FocusState
internal typealias FrameworkElement = microsoft.ui.xaml.FrameworkElement
internal typealias RoutedEventHandler = microsoft.ui.xaml.RoutedEventHandler
internal typealias SizeChangedEventHandler = microsoft.ui.xaml.SizeChangedEventHandler
internal typealias UIElement = microsoft.ui.xaml.UIElement
internal typealias Window = microsoft.ui.xaml.Window
internal typealias AutomationProperties = microsoft.ui.xaml.automation.AutomationProperties
internal typealias AccessibilityView = microsoft.ui.xaml.automation.peers.AccessibilityView
internal typealias AutomationControlType = microsoft.ui.xaml.automation.peers.AutomationControlType
internal typealias AutomationEvents = microsoft.ui.xaml.automation.peers.AutomationEvents
internal typealias AutomationLiveSetting = microsoft.ui.xaml.automation.peers.AutomationLiveSetting
internal typealias AutomationNavigationDirection = microsoft.ui.xaml.automation.peers.AutomationNavigationDirection
internal typealias AutomationOrientation = microsoft.ui.xaml.automation.peers.AutomationOrientation
internal typealias AutomationPeer = microsoft.ui.xaml.automation.peers.AutomationPeer
internal typealias AutomationStructureChangeType = microsoft.ui.xaml.automation.peers.AutomationStructureChangeType
internal typealias PatternInterface = microsoft.ui.xaml.automation.peers.PatternInterface
internal typealias Grid = microsoft.ui.xaml.controls.Grid
internal typealias SwapChainPanel = microsoft.ui.xaml.controls.SwapChainPanel
internal typealias CharacterReceivedRoutedEventArgs = microsoft.ui.xaml.input.CharacterReceivedRoutedEventArgs
internal typealias KeyEventHandler = microsoft.ui.xaml.input.KeyEventHandler
internal typealias KeyRoutedEventArgs = microsoft.ui.xaml.input.KeyRoutedEventArgs
internal typealias PointerEventHandler = microsoft.ui.xaml.input.PointerEventHandler
internal typealias PointerRoutedEventArgs = microsoft.ui.xaml.input.PointerRoutedEventArgs
internal typealias CompositionTarget = microsoft.ui.xaml.media.CompositionTarget

// Windows App SDK microsoft.ui.xaml.media.dxinterop.h, ISwapChainPanelNative
internal const val swapChainPanelNativeId = "63AAD0B8-7C24-40FF-85A8-640D944CC325"

internal fun PointerPoint.winuiDeviceType(): WinUIPointerDeviceType =
    when (val type = pointerDeviceType) {
        PointerDeviceType.Touchpad -> WinUIPointerDeviceType.TOUCHPAD
        else -> type.toWinUIDeviceType()
    }

internal fun wrapForFocus(grid: Grid): FrameworkElement = grid

internal fun WinUISkiaHost.keyboardTarget() = renderPanel

internal fun WinUISkiaHost.enableTabFocus() {
    component.isTabStop = true
    renderPanel.isTabStop = true
}

internal fun setXamlControlType(element: UIElement, type: AutomationControlType) {
    AutomationProperties.setAutomationControlType(element, type)
}
