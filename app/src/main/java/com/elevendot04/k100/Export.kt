package com.elevendot04.k100

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.graphics.*
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.widget.Toast
import com.android.apksig.ApkSigner
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import kotlin.math.max

/** Renders every glyph in the chosen style, then builds, signs and installs the pack. */
object Export {
    fun run(c: Context, masks: List<Pair<String, Bitmap>>, style: Style, background: Int, foreground: Int) {
        val icons = masks.mapNotNull { (pkg, mask) ->
            val component = c.packageManager.getLaunchIntentForPackage(pkg)?.component ?: return@mapNotNull null
            PackWriter.Icon(component.flattenToString(), png(mask, style.shape, background, foreground))
        }
        val unsigned = File(c.cacheDir, "pack-unsigned.apk")
        val signed = File(c.cacheDir, "pack.apk")
        PackWriter.write(unsigned, icons, (System.currentTimeMillis() / 60000).toInt())
        sign(unsigned, signed)
        install(c, signed)
    }

    /** The shape is baked into the pixels, so the launcher has no layers to re-mask. */
    private fun png(mask: Bitmap, shape: Int, background: Int, foreground: Int): ByteArray {
        val size = 192f
        val out = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = background }
        // corner percentages match the previews in Style.kt
        val radius = size * listOf(50, 34, 18, 0)[shape] / 100f
        canvas.drawRoundRect(0f, 0f, size, size, radius, radius, paint)
        val scale = size * 0.56f / max(mask.width, mask.height)
        val w = mask.width * scale
        val h = mask.height * scale
        paint.colorFilter = PorterDuffColorFilter(foreground, PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(mask, null, RectF((size - w) / 2, (size - h) / 2, (size + w) / 2, (size + h) / 2), paint)
        return ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    /** The key never leaves this phone; the same key lets a rebuilt pack install as an update. */
    private fun sign(input: File, output: File) {
        val alias = "k100-pack"
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!store.containsAlias(alias)) {
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore").apply {
                initialize(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                    .setKeySize(2048)
                    .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                    .build())
                generateKeyPair()
            }
        }
        val signer = ApkSigner.SignerConfig.Builder("k100", store.getKey(alias, null) as PrivateKey,
            listOf(store.getCertificate(alias) as X509Certificate)).build()
        ApkSigner.Builder(listOf(signer))
            .setInputApk(input).setOutputApk(output)
            .setMinSdkVersion(33)
            .setV1SigningEnabled(false).setV2SigningEnabled(true)
            .build().sign()
    }

    private fun install(c: Context, apk: File) {
        val installer = c.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("pack", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val result = PendingIntent.getBroadcast(c, id, Intent(c, InstallReceiver::class.java),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            session.commit(result.intentSender)
        }
    }
}

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    ?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            PackageInstaller.STATUS_SUCCESS ->
                Toast.makeText(context, "Pack installed. Apply it in Personalisation, Icons.", Toast.LENGTH_LONG).show()
            else -> Toast.makeText(context, "Install failed: " + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE), Toast.LENGTH_LONG).show()
        }
    }
}
