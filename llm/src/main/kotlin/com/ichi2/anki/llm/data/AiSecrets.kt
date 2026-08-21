// SPDX-License-Identifier: GPL-3.0-or-later

// EncryptedSharedPreferences/MasterKey are deprecated in favor of a lower-level Tink API, but
// remain the simplest correct option for storing a single encrypted value.
@file:Suppress("DEPRECATION")

package com.ichi2.anki.llm.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Device-local API tokens for saved LLM connection profiles, keyed by [ConnectionProfileConfig.id]
 * and backed by [EncryptedSharedPreferences] so they're not stored in plaintext.
 *
 * Deliberately not part of [AiConfigStore] / [com.ichi2.anki.libanki.Collection.config] -- a
 * token must not ride inside the collection payload that syncs via AnkiWeb, unlike the rest of a
 * profile (endpoint, model, pricing -- see [ConnectionProfileConfig]). That split means a profile
 * synced in from another device has no token here until the user enters one on this device too;
 * see [activeLlmConfig].
 */
class AiSecrets(
    context: Context,
) {
    private val prefs: SharedPreferences by lazy { createEncryptedPrefs(context.applicationContext) }

    fun getToken(profileId: Long): String = prefs.getString(tokenKey(profileId), "").orEmpty()

    fun setToken(
        profileId: Long,
        token: String,
    ) {
        if (token.isBlank()) {
            prefs.edit().remove(tokenKey(profileId)).apply()
        } else {
            prefs.edit().putString(tokenKey(profileId), token).apply()
        }
    }

    fun removeToken(profileId: Long) {
        prefs.edit().remove(tokenKey(profileId)).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private fun tokenKey(profileId: Long) = "$KEY_TOKEN_PREFIX$profileId"

    private fun createEncryptedPrefs(context: Context): SharedPreferences {
        val masterKey =
            MasterKey
                .Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
        return EncryptedSharedPreferences.create(
            context,
            PREFS_FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private companion object {
        const val PREFS_FILE_NAME = "ankidroid_llm_secrets"
        const val KEY_TOKEN_PREFIX = "token_"
    }
}
