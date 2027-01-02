package org.jetbrains.skiko.winui

import microsoft.ui.xaml.automation.ExpandCollapseState
import microsoft.ui.xaml.automation.ScrollAmount
import microsoft.ui.xaml.automation.ToggleState
import microsoft.ui.xaml.automation.provider.IExpandCollapseProvider
import microsoft.ui.xaml.automation.provider.IInvokeProvider
import microsoft.ui.xaml.automation.provider.IRangeValueProvider
import microsoft.ui.xaml.automation.provider.IRawElementProviderSimple
import microsoft.ui.xaml.automation.provider.IScrollProvider
import microsoft.ui.xaml.automation.provider.ISelectionItemProvider
import microsoft.ui.xaml.automation.provider.IToggleProvider
import microsoft.ui.xaml.automation.provider.IValueProvider

internal class WinUIAutomationPatterns(
    private val model: () -> WinUIAccessibilityAutomationModel,
    private val provider: () -> WinUIAccessibilityProvider?,
    private val container: (Long) -> IRawElementProviderSimple?,
) {
    private var target: WinUIPatternTarget? = null
    private val cached = mutableMapOf<PatternInterface, Any>()

    fun get(node: WinUIAccessibilityAutomationNode, pattern: PatternInterface): Any? {
        val id = node.nodeId
        val current = target?.takeIf { it.id == id } ?: WinUIPatternTarget(id, model, provider).also {
            cached.clear()
            target = it
        }
        if (pattern !in node.patterns && !current.supports(pattern)) return null
        return cached.getOrPut(pattern) {
            when (pattern) {
                PatternInterface.Invoke -> WinUIInvokeProvider(current)
                PatternInterface.Value -> WinUIValueProvider(current)
                PatternInterface.Toggle -> WinUIToggleProvider(current)
                PatternInterface.RangeValue -> WinUIRangeValueProvider(current)
                PatternInterface.ExpandCollapse -> WinUIExpandCollapseProvider(current)
                PatternInterface.SelectionItem -> WinUISelectionItemProvider(current) { container(id) }
                PatternInterface.Scroll -> WinUIScrollProvider(current)
                else -> return null
            }
        }
    }
}

// UIA retains providers across snapshot changes. Resolve state and callbacks on every call.
internal class WinUIPatternTarget(
    val id: Long,
    val model: () -> WinUIAccessibilityAutomationModel,
    private val provider: () -> WinUIAccessibilityProvider?,
) {
    val node get() = model().node(id)
    private val extensions get() = provider() as? WinUIAccessibilityPatternProvider
    val range get() = extensions?.range(id)
    val selection get() = extensions?.selectionItem(id)
    val scroll get() = extensions?.scroll(id)

    fun supports(pattern: PatternInterface) = when (pattern) {
        PatternInterface.RangeValue -> range != null
        PatternInterface.SelectionItem -> selection != null
        PatternInterface.Scroll -> scroll != null
        else -> false
    }

    fun can(action: WinUIAccessibilityAction) = node?.let { it.enabled && action in it.actions } == true

    fun click() {
        if (can(WinUIAccessibilityAction.CLICK)) model().invoke(id)
    }
}

internal class WinUIInvokeProvider(private val target: WinUIPatternTarget) : IInvokeProvider {
    override fun invoke() = target.click()
}

internal class WinUIValueProvider(private val target: WinUIPatternTarget) : IValueProvider {
    override val value get() = target.node?.takeUnless { it.password }?.value.orEmpty()
    override val isReadOnly get() = !target.can(WinUIAccessibilityAction.SET_TEXT)
    override fun setValue(value: String) {
        if (!isReadOnly) target.model().setText(target.id, value)
    }
}

internal class WinUIToggleProvider(private val target: WinUIPatternTarget) : IToggleProvider {
    override val toggleState get() = when (target.node?.checked) {
        true -> ToggleState.On
        false -> ToggleState.Off
        null -> ToggleState.Indeterminate
    }
    override fun toggle() = target.click()
}

internal class WinUIExpandCollapseProvider(private val target: WinUIPatternTarget) : IExpandCollapseProvider {
    override val expandCollapseState get() = when (target.node?.expanded) {
        true -> ExpandCollapseState.Expanded
        false -> ExpandCollapseState.Collapsed
        null -> ExpandCollapseState.PartiallyExpanded
    }
    override fun expand() {
        if (target.can(WinUIAccessibilityAction.EXPAND)) target.model().expand(target.id)
    }
    override fun collapse() {
        if (target.can(WinUIAccessibilityAction.COLLAPSE)) target.model().collapse(target.id)
    }
}

internal class WinUIRangeValueProvider(private val target: WinUIPatternTarget) : IRangeValueProvider {
    override val value get() = target.range?.value ?: target.node?.value?.toDoubleOrNull() ?: 0.0
    override val minimum get() = target.range?.minimum ?: minOf(0.0, value)
    override val maximum get() = target.range?.maximum ?: maxOf(100.0, value)
    override val smallChange get() = target.range?.smallChange ?: 1.0
    override val largeChange get() = target.range?.largeChange ?: 10.0
    override val isReadOnly get() = target.node?.enabled != true || (target.range?.let { it.setValue == null }
        ?: (!target.can(WinUIAccessibilityAction.INCREMENT) && !target.can(WinUIAccessibilityAction.DECREMENT)))

    override fun setValue(value: Double) {
        if (isReadOnly || value !in minimum..maximum) return
        val range = target.range
        if (range != null) {
            range.setValue?.invoke(value)
            return
        }
        // Older Compose snapshots only expose directional steps.
        if (value > this.value && target.can(WinUIAccessibilityAction.INCREMENT)) target.model().increment(target.id)
        else if (value < this.value && target.can(WinUIAccessibilityAction.DECREMENT)) target.model().decrement(target.id)
    }
}

internal class WinUISelectionItemProvider(
    private val target: WinUIPatternTarget,
    private val container: () -> IRawElementProviderSimple?,
) : ISelectionItemProvider {
    override val isSelected get() = target.node?.selected == true
    override val selectionContainer get() = container()
    override fun select() {
        if (target.node?.enabled == true) target.selection?.select?.invoke() ?: addToSelection()
    }
    override fun addToSelection() {
        if (!isSelected && target.node?.enabled == true) target.selection?.addToSelection?.invoke() ?: target.click()
    }
    override fun removeFromSelection() {
        if (isSelected && target.node?.enabled == true) target.selection?.removeFromSelection?.invoke() ?: target.click()
    }
}

internal class WinUIScrollProvider(private val target: WinUIPatternTarget) : IScrollProvider {
    override val horizontalScrollPercent get() = target.scroll?.horizontalPercent ?: -1.0
    override val verticalScrollPercent get() = target.scroll?.verticalPercent ?: -1.0
    override val horizontalViewSize get() = target.scroll?.horizontalViewSize ?: 100.0
    override val verticalViewSize get() = target.scroll?.verticalViewSize ?: 100.0
    override val horizontallyScrollable get() = horizontalScrollPercent >= 0
    override val verticallyScrollable get() = verticalScrollPercent >= 0
    override fun scroll(horizontalAmount: ScrollAmount, verticalAmount: ScrollAmount) {
        if (target.node?.enabled == true) target.scroll?.scroll?.invoke(horizontalAmount.toAmount(), verticalAmount.toAmount())
    }
    override fun setScrollPercent(horizontalPercent: Double, verticalPercent: Double) {
        if (target.node?.enabled == true) target.scroll?.setScrollPercent?.invoke(horizontalPercent, verticalPercent)
    }
}

private fun ScrollAmount.toAmount() = when (this) {
    ScrollAmount.SmallIncrement -> WinUIAccessibilityScrollAmount.SMALL_INCREMENT
    ScrollAmount.LargeIncrement -> WinUIAccessibilityScrollAmount.LARGE_INCREMENT
    ScrollAmount.SmallDecrement -> WinUIAccessibilityScrollAmount.SMALL_DECREMENT
    ScrollAmount.LargeDecrement -> WinUIAccessibilityScrollAmount.LARGE_DECREMENT
    else -> WinUIAccessibilityScrollAmount.NONE
}
