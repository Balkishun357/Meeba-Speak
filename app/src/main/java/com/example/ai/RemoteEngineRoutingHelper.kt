package com.example.ai

import com.example.config.RemoteAppConfigPolicy
import com.example.config.RemoteAppConfigStore
import com.example.config.ResolvedEngineRouting
import com.google.firebase.ai.type.ThinkingLevel

/**
 * Shared runtime model & thinking-level resolver for all standard Firebase AI engines.
 * Routes through `global.engines[engineId]` with safe fallback to global/bundled defaults,
 * and guarantees `gemini-4-hydrogen` NEVER receives `ThinkingLevel.MINIMAL`.
 */
internal object RemoteEngineRoutingHelper {

    fun resolve(engineId: String): ResolvedEngineRouting =
        RemoteAppConfigStore.resolveEngine(engineId)

    fun toThinkingLevel(
        modelName: String,
        rawLevel: String?,
        defaultLevel: ThinkingLevel,
        defaultLevelName: String
    ): ThinkingLevel {
        val safe = RemoteAppConfigPolicy.enforceThinkingLevel(
            modelName = modelName,
            rawLevel = rawLevel,
            defaultLevel = defaultLevelName
        )
        return when (safe) {
            "MINIMAL" -> ThinkingLevel.MINIMAL
            "LOW" -> ThinkingLevel.LOW
            "MEDIUM" -> ThinkingLevel.MEDIUM
            "HIGH" -> ThinkingLevel.HIGH
            else -> defaultLevel
        }
    }

    fun primaryThinkingLevel(routing: ResolvedEngineRouting): ThinkingLevel =
        toThinkingLevel(routing.primaryModel, routing.primaryThinkingLevel, ThinkingLevel.LOW, "LOW")

    fun fallbackThinkingLevel(routing: ResolvedEngineRouting): ThinkingLevel =
        toThinkingLevel(routing.fallbackModel, routing.fallbackThinkingLevel, ThinkingLevel.MINIMAL, "MINIMAL")
}
