package com.dshrelay.app.util

import com.dshrelay.core.data.ModelChoice
import com.dshrelay.core.data.ReasoningChoice
import com.dshrelay.core.data.RelayOptions
import com.dshrelay.core.data.SessionSettings

/**
 * Pure capability-aware mapping of plugin options + session settings to what the composer shows.
 * Nothing here hard-codes model or reasoning names; every value comes from [RelayOptions].
 */
object ComposerSettings {
    fun modelsSelectable(options: RelayOptions): Boolean = options.modelsSupported && options.models.isNotEmpty()

    fun effectiveModel(options: RelayOptions, settings: SessionSettings): ModelChoice? {
        val wanted = settings.modelId ?: options.defaultModelId
        return options.models.firstOrNull { it.id == wanted }
            ?: options.models.firstOrNull { it.id == options.defaultModelId }
            ?: options.models.firstOrNull()
    }

    /** Label inside the model pill. */
    fun modelPillLabel(options: RelayOptions, settings: SessionSettings): String = when {
        !options.modelsSupported -> "模型不可用"
        else -> effectiveModel(options, settings)?.label ?: "默认模型"
    }

    /** Right-hand value of the "模型" selector row. */
    fun modelSelectorValue(options: RelayOptions, settings: SessionSettings): String = when {
        !options.modelsSupported || options.models.isEmpty() -> "不支持"
        else -> effectiveModel(options, settings)?.label ?: "默认模型"
    }

    fun reasoningChoice(options: RelayOptions, settings: SessionSettings): ReasoningChoice? {
        val reasoning = effectiveModel(options, settings)?.reasoning ?: return null
        return reasoning.takeIf { it.supported && it.options.isNotEmpty() }
    }

    fun reasoningSelectable(options: RelayOptions, settings: SessionSettings): Boolean =
        reasoningChoice(options, settings) != null

    fun currentReasoningId(options: RelayOptions, settings: SessionSettings): String? {
        val reasoning = reasoningChoice(options, settings) ?: return null
        val wanted = settings.reasoning
        return reasoning.options.firstOrNull { it.id == wanted }?.id
            ?: reasoning.defaultOptionId?.takeIf { id -> reasoning.options.any { it.id == id } }
            ?: reasoning.options.firstOrNull()?.id
    }

    fun reasoningLabel(options: RelayOptions, settings: SessionSettings): String {
        val reasoning = reasoningChoice(options, settings) ?: return "不支持"
        val id = currentReasoningId(options, settings)
        return reasoning.options.firstOrNull { it.id == id }?.label ?: "默认"
    }

    /** Reasoning to send together with a model selection: keep the current one if the new model supports it. */
    fun reasoningForModel(model: ModelChoice, currentReasoningId: String?): String? {
        val reasoning = model.reasoning
        if (!reasoning.supported || reasoning.options.isEmpty()) return null
        if (currentReasoningId != null && reasoning.options.any { it.id == currentReasoningId }) return currentReasoningId
        reasoning.defaultOptionId?.takeIf { id -> reasoning.options.any { it.id == id } }?.let { return it }
        return reasoning.options.first().id
    }

    fun teamSelectorValue(options: RelayOptions, settings: SessionSettings): String = when {
        !options.teamSupported -> "不支持"
        settings.teamEnabled -> "开启"
        else -> "关闭"
    }

    /** Supported parallel limit range, or null when the plugin cannot configure it from the phone. */
    fun teamParallelRange(options: RelayOptions): IntRange? {
        if (!options.teamSupported || !options.teamParallelSupported) return null
        val min = options.teamParallelMin ?: return null
        val max = options.teamParallelMax ?: return null
        return if (min <= max) min..max else null
    }

    fun teamParallelValue(options: RelayOptions, settings: SessionSettings): Int? {
        val range = teamParallelRange(options) ?: return null
        return (settings.teamMaxParallel ?: options.teamParallelDefault ?: range.first).coerceIn(range.first, range.last)
    }

    /** Honest capability note shown inside the team sheet. */
    fun teamUnavailableNote(options: RelayOptions): String? = when {
        !options.teamSupported -> "当前 DSH 版本不支持智能体团队协作，无法在手机上开启或调整。"
        !options.teamParallelSupported -> "当前 DSH 版本不支持在手机上设置上限"
        teamParallelRange(options) == null -> "当前 DSH 版本不支持在手机上设置上限"
        else -> null
    }
}
