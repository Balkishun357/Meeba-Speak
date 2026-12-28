package com.example.config

/**
 * Pure state machine governing remote 3D avatar replacement:
 * - Keeps the existing working avatar visible while downloading and validating a replacement.
 * - Stages a verified replacement path without replacing the visible model until Filament succeeds.
 * - Promotes the candidate to active & last-working ONLY after Filament confirms successful loading.
 * - On download, validation, or Filament load failure, preserves the previous working model.
 * - Falls back to the bundled default ONLY when no working remote model exists or the published
 *   configuration explicitly selects the bundled default.
 */
data class AvatarReplacementState(
    val activePath: String,
    val lastWorkingCustomPath: String? = null,
    val pendingCandidatePath: String? = null,
    val pendingCandidateRequestKey: String? = null,
    val pendingCandidateOverrides: RemoteGlbOverrides? = null,
    val failedRequestKey: String? = null,
    val isFetching: Boolean = false,
    val fallbackReason: String? = null
) {
    /**
     * Applies a newly resolved remote config snapshot without prematurely discarding the
     * currently displayed working custom avatar.
     */
    fun onConfigResolved(
        bundledAssetPath: String,
        wantsCustom: Boolean,
        requestKey: String?,
        cachedPath: String?,
        overrides: RemoteGlbOverrides?
    ): AvatarReplacementState {
        if (!wantsCustom) {
            return copy(
                activePath = bundledAssetPath,
                pendingCandidatePath = null,
                pendingCandidateRequestKey = null,
                pendingCandidateOverrides = null,
                failedRequestKey = null,
                isFetching = false,
                fallbackReason = null
            )
        }

        if (cachedPath != null && activePath == cachedPath) {
            return copy(
                pendingCandidatePath = null,
                pendingCandidateRequestKey = null,
                pendingCandidateOverrides = null,
                isFetching = false,
                fallbackReason = null
            )
        }

        if (cachedPath != null && lastWorkingCustomPath == null && requestKey != failedRequestKey) {
            // No working remote model is loaded yet, so start directly on the cached candidate.
            // (Filament initial attach falls back to bundledAssetPath if the file is unreadable.)
            return copy(
                activePath = cachedPath,
                pendingCandidatePath = null,
                pendingCandidateRequestKey = null,
                pendingCandidateOverrides = null,
                isFetching = false
            )
        }

        if (cachedPath != null && requestKey != failedRequestKey) {
            // A working model is already visible: stage the cached replacement instead of swapping early.
            return copy(
                pendingCandidatePath = cachedPath,
                pendingCandidateRequestKey = requestKey,
                pendingCandidateOverrides = overrides,
                isFetching = false
            )
        }

        val preservedActive = lastWorkingCustomPath ?: bundledAssetPath
        val alreadyFailed = requestKey != null && requestKey == failedRequestKey
        return copy(
            activePath = preservedActive,
            pendingCandidatePath = null,
            pendingCandidateRequestKey = null,
            pendingCandidateOverrides = null,
            isFetching = !alreadyFailed && cachedPath == null
        )
    }

    fun onDownloadStarted(requestKey: String): AvatarReplacementState {
        if (requestKey == failedRequestKey) return this
        return copy(isFetching = true)
    }

    fun onDownloadSucceeded(
        requestKey: String,
        verifiedLocalPath: String,
        overrides: RemoteGlbOverrides?
    ): AvatarReplacementState {
        if (activePath == verifiedLocalPath) {
            return copy(
                pendingCandidatePath = null,
                pendingCandidateRequestKey = null,
                pendingCandidateOverrides = null,
                failedRequestKey = null,
                isFetching = false,
                fallbackReason = null
            )
        }
        return copy(
            pendingCandidatePath = verifiedLocalPath,
            pendingCandidateRequestKey = requestKey,
            pendingCandidateOverrides = overrides,
            failedRequestKey = null,
            isFetching = false,
            fallbackReason = null
        )
    }

    fun onDownloadFailed(
        requestKey: String,
        bundledAssetPath: String,
        reason: String?
    ): AvatarReplacementState = copy(
        activePath = lastWorkingCustomPath ?: bundledAssetPath,
        pendingCandidatePath = null,
        pendingCandidateRequestKey = null,
        pendingCandidateOverrides = null,
        failedRequestKey = requestKey,
        isFetching = false,
        fallbackReason = reason
    )

    fun onFilamentLoaded(
        loadedPath: String,
        isCustomLocalPath: Boolean
    ): AvatarReplacementState {
        val clearedPending = pendingCandidatePath == null || pendingCandidatePath == loadedPath
        return if (isCustomLocalPath) {
            copy(
                activePath = loadedPath,
                lastWorkingCustomPath = loadedPath,
                pendingCandidatePath = if (clearedPending) null else pendingCandidatePath,
                pendingCandidateRequestKey = if (clearedPending) null else pendingCandidateRequestKey,
                pendingCandidateOverrides = if (clearedPending) null else pendingCandidateOverrides,
                failedRequestKey = if (pendingCandidatePath == loadedPath) null else failedRequestKey,
                fallbackReason = if (pendingCandidatePath == loadedPath) null else fallbackReason
            )
        } else {
            copy(
                activePath = loadedPath,
                pendingCandidatePath = if (clearedPending) null else pendingCandidatePath,
                pendingCandidateRequestKey = if (clearedPending) null else pendingCandidateRequestKey,
                pendingCandidateOverrides = if (clearedPending) null else pendingCandidateOverrides
            )
        }
    }

    fun onFilamentReplacementFailed(
        candidatePath: String,
        requestKey: String?,
        bundledAssetPath: String,
        reason: String?
    ): AvatarReplacementState {
        val preserved = lastWorkingCustomPath
            ?: activePath.takeIf { it != candidatePath }
            ?: bundledAssetPath
        return copy(
            activePath = preserved,
            pendingCandidatePath = if (pendingCandidatePath == candidatePath) null else pendingCandidatePath,
            pendingCandidateRequestKey = if (pendingCandidatePath == candidatePath) null else pendingCandidateRequestKey,
            pendingCandidateOverrides = if (pendingCandidatePath == candidatePath) null else pendingCandidateOverrides,
            failedRequestKey = requestKey ?: failedRequestKey,
            isFetching = false,
            fallbackReason = reason
        )
    }

    companion object {
        fun initial(
            bundledAssetPath: String,
            wantsCustom: Boolean,
            cachedTargetPath: String?,
            lastWorkingCustomPath: String?
        ): AvatarReplacementState {
            val startPath = when {
                !wantsCustom -> bundledAssetPath
                cachedTargetPath != null -> cachedTargetPath
                lastWorkingCustomPath != null -> lastWorkingCustomPath
                else -> bundledAssetPath
            }
            return AvatarReplacementState(
                activePath = startPath,
                lastWorkingCustomPath = lastWorkingCustomPath
            )
        }
    }
}
