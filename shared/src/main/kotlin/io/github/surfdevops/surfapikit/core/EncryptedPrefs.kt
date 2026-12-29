package io.github.surfdevops.surfapikit.core

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.KeyStore

/**
 * Abre um [EncryptedSharedPreferences] sem derrubar o app quando o arquivo não abre mais
 * (chave do Keystore perdida, dados restaurados de outro aparelho, arquivo corrompido).
 *
 * Nesses casos o conteúdo já é irrecuperável: recomeçar com um arquivo vazio leva o usuário ao
 * login, em vez de fechar o app a cada abertura.
 */
object EncryptedPrefs {
    private const val TAG = "EncryptedPrefs"

    fun open(context: Context, name: String): SharedPreferences =
        openWithRecovery(
            create = { create(context, name) },
            deleteFile = { context.deleteSharedPreferences(name) },
            deleteMasterKey = {
                KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                    .deleteEntry(MasterKey.DEFAULT_MASTER_KEY_ALIAS)
            },
            onFailure = { step, error -> Log.w(TAG, "$name: $step falhou (${error.javaClass.simpleName})") },
        )

    private fun create(context: Context, name: String): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        val prefs = EncryptedSharedPreferences.create(
            context,
            name,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
        // Abrir não garante que os valores decifrem; ler tudo revela o problema aqui.
        prefs.all
        return prefs
    }
}

/**
 * Do menos ao mais destrutivo. A primeira repetição existe porque o Keystore de alguns
 * aparelhos falha de forma passageira: apagar na primeira falha deslogaria à toa.
 */
internal fun <T> openWithRecovery(
    create: () -> T,
    deleteFile: () -> Unit,
    deleteMasterKey: () -> Unit,
    onFailure: (step: String, error: Exception) -> Unit = { _, _ -> },
): T {
    val steps = listOf<Pair<String, () -> Unit>>(
        "abrir" to {},
        "repetir" to {},
        "recriar o arquivo" to deleteFile,
    )
    for ((step, prepare) in steps) {
        try {
            prepare()
            return create()
        } catch (e: Exception) {
            onFailure(step, e)
        }
    }
    deleteFile()
    deleteMasterKey()
    return create()
}
