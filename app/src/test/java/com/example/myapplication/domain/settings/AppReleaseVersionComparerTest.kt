package com.example.myapplication.domain.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppReleaseVersionComparerTest {

    @Test
    fun same_core_beta_vs_plain_no_banner() {
        assertFalse(AppReleaseVersionComparer.isRemoteSemanticallyNewer("3.2.7", "v3.2.7-Beta"))
    }

    @Test
    fun same_core_debug_vs_beta_no_banner() {
        assertFalse(AppReleaseVersionComparer.isRemoteSemanticallyNewer("3.2.7-debug", "v3.2.7-Beta"))
    }

    @Test
    fun newer_patch_returns_true() {
        assertTrue(AppReleaseVersionComparer.isRemoteSemanticallyNewer("v3.2.5", "3.2.7"))
        assertTrue(AppReleaseVersionComparer.isRemoteSemanticallyNewer("3.2.5", "v3.2.7-Beta"))
    }

    @Test
    fun equal_release_no_banner() {
        assertFalse(AppReleaseVersionComparer.isRemoteSemanticallyNewer("3.2.7", "v3.2.7"))
        assertFalse(AppReleaseVersionComparer.isRemoteSemanticallyNewer("v3.2.7", "v3.2.7"))
    }

    @Test
    fun local_newer_than_remote_no_banner() {
        assertFalse(AppReleaseVersionComparer.isRemoteSemanticallyNewer("v3.2.8", "3.2.7"))
    }

    @Test
    fun same_triple_dual_prerelease_no_banner() {
        assertFalse(AppReleaseVersionComparer.isRemoteSemanticallyNewer("1.0.0-beta.1", "v1.0.0-rc.1"))
    }

    @Test
    fun suffix_never_decides_only_the_numbers() {
        assertTrue(AppReleaseVersionComparer.isRemoteSemanticallyNewer("v3.3.8-Beta", "v3.3.9-Stable"))
        assertTrue(AppReleaseVersionComparer.isRemoteSemanticallyNewer("v3.3.8-Stable", "v3.3.9-Beta"))
        assertTrue(AppReleaseVersionComparer.isRemoteSemanticallyNewer("v3.3.9-Beta", "v3.4.0-Stable"))
        assertTrue(AppReleaseVersionComparer.isRemoteSemanticallyNewer("v3.9.9-Beta", "v4.0.0-Beta"))
        assertFalse(AppReleaseVersionComparer.isRemoteSemanticallyNewer("v3.3.8-Beta", "v3.3.8-Stable"))
        assertFalse(AppReleaseVersionComparer.isRemoteSemanticallyNewer("v3.3.8-Stable", "v3.3.8-Beta"))
    }

    @Test
    fun alpha_remote_is_ignored() {
        assertFalse(AppReleaseVersionComparer.isRemoteSemanticallyNewer("v3.3.8-Beta", "v3.3.9-Alpha"))
        assertFalse(AppReleaseVersionComparer.isRemoteSemanticallyNewer("v3.3.8-Beta", "v4.0.0-alpha.2"))
        assertTrue(AppReleaseVersionComparer.isRemoteSemanticallyNewer("v3.3.8-Alpha", "v3.3.9-Beta"))
    }

    @Test
    fun alpha_remote_counts_as_newer_when_alpha_channel_is_on() {
        assertTrue(AppReleaseVersionComparer.isRemoteSemanticallyNewer("v3.3.8-Beta", "v3.3.9-Alpha", allowAlpha = true))
        assertTrue(AppReleaseVersionComparer.isRemoteSemanticallyNewer("v3.3.8-Beta", "v4.0.0-alpha.2", allowAlpha = true))
        assertFalse(AppReleaseVersionComparer.isRemoteSemanticallyNewer("v3.3.9-Beta", "v3.3.9-Alpha", allowAlpha = true))
        assertFalse(AppReleaseVersionComparer.isRemoteSemanticallyNewer("v3.4.0-Beta", "v3.3.9-Alpha", allowAlpha = true))
    }

    @Test
    fun alpha_channel_follows_the_installed_build_until_the_user_chooses() {
        assertTrue(AppReleaseVersionComparer.alphaChannelOn(null, "v3.8.8-Alpha"))
        assertFalse(AppReleaseVersionComparer.alphaChannelOn(null, "v3.7.2-Beta"))
        assertFalse(AppReleaseVersionComparer.alphaChannelOn(false, "v3.8.8-Alpha"))
        assertTrue(AppReleaseVersionComparer.alphaChannelOn(true, "v3.7.2-Beta"))
    }

    @Test
    fun uppercase_v_prefix_parses_like_lowercase() {
        assertFalse(AppReleaseVersionComparer.isRemoteSemanticallyNewer("V3.3.4-Beta", "v3.3.4-Beta"))
        assertFalse(AppReleaseVersionComparer.isRemoteSemanticallyNewer("V3.3.4-Beta", "v3.3.3-Alpha"))
        assertTrue(AppReleaseVersionComparer.isRemoteSemanticallyNewer("V3.3.4-Beta", "v3.3.5-Beta"))
    }
}
