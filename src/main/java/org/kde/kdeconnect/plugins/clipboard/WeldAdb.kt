/*
 * SPDX-FileCopyrightText: 2026 Marco
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */
package org.kde.kdeconnect.plugins.clipboard

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.sun.security.x509.AlgorithmId
import android.sun.security.x509.CertificateAlgorithmId
import android.sun.security.x509.CertificateExtensions
import android.sun.security.x509.CertificateIssuerName
import android.sun.security.x509.CertificateSerialNumber
import android.sun.security.x509.CertificateSubjectName
import android.sun.security.x509.CertificateValidity
import android.sun.security.x509.CertificateVersion
import android.sun.security.x509.CertificateX509Key
import android.sun.security.x509.KeyIdentifier
import android.sun.security.x509.SubjectKeyIdentifierExtension
import android.sun.security.x509.X500Name
import android.sun.security.x509.X509CertImpl
import android.sun.security.x509.X509CertInfo
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.annotation.WorkerThread
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import java.io.File
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.concurrent.TimeUnit

/**
 * Weld's built-in replacement for what Shizuku does for us: a connection to this phone's own
 * Wireless debugging, the same thing `adb` on a PC uses, so Weld can run a command as the shell
 * user (uid 2000) - which is all the clipboard watcher needs.
 *
 * Pairing happens once (the 6-digit code from Android's "Pair device with pairing code" screen);
 * Android then remembers Weld's key, and later connections need no code. The key and its
 * self-signed certificate live in Weld's no-backup storage, so they never leave the phone.
 *
 * Every call here blocks: run it off the main thread.
 */
@RequiresApi(Build.VERSION_CODES.R)
class WeldAdb private constructor(context: Context) : AbsAdbConnectionManager() {

    private val keyFile = File(dir(context), "key.pk8")
    private val certFile = File(dir(context), "cert.der")
    private val privateKey: PrivateKey
    private val certificate: Certificate

    init {
        api = Build.VERSION.SDK_INT
        setTimeout(10, TimeUnit.SECONDS)
        val loaded = load()
        if (loaded != null) {
            privateKey = loaded.first
            certificate = loaded.second
        } else {
            val generated = generate()
            privateKey = generated.first
            certificate = generated.second
            keyFile.writeBytes(privateKey.encoded)
            certFile.writeBytes(certificate.encoded)
        }
    }

    override fun getPrivateKey(): PrivateKey = privateKey
    override fun getCertificate(): Certificate = certificate
    // How Weld shows up in Android's list of paired devices.
    override fun getDeviceName(): String = "Weld"

    /** Pairs with the code and port shown on Android's "Pair device with pairing code" screen. */
    @WorkerThread
    fun pairWith(port: Int, code: String): Boolean = pair(LOCALHOST, port, code)

    /**
     * Connects to Wireless debugging, finding its port (which changes every time it's switched
     * on) through the phone's own network announcement. False if it isn't on or can't be found
     * in time; throws AdbPairingRequiredException if Android no longer knows Weld's key.
     */
    @WorkerThread
    fun connectToSelf(timeoutMillis: Long): Boolean {
        if (isConnected) return true
        return connectTls(appContext, timeoutMillis)
    }

    /** Runs a shell command as uid 2000 and returns what it printed, once it exits. */
    @WorkerThread
    fun shell(command: String): String {
        openStream("shell:$command").use { stream ->
            val output = java.io.ByteArrayOutputStream()
            val input = stream.openInputStream()
            val buffer = ByteArray(4096)
            try {
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    output.write(buffer, 0, n)
                }
            } catch (e: java.io.IOException) {
                // The library reports a command that has ended as a closed stream, not as EOF.
                if (!stream.isClosed) throw e
            }
            return output.toString(Charsets.UTF_8.name())
        }
    }

    private fun load(): Pair<PrivateKey, Certificate>? {
        if (!keyFile.isFile || !certFile.isFile) return null
        return try {
            val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
            val cert = certFile.inputStream().use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
            key to cert
        } catch (t: Throwable) {
            Log.w(TAG, "Stored key unreadable, making a new one (Weld will need pairing again)", t)
            null
        }
    }

    private fun generate(): Pair<PrivateKey, Certificate> {
        val generator = KeyPairGenerator.getInstance("RSA")
        generator.initialize(2048, SecureRandom())
        val pair = generator.generateKeyPair()
        // Android only looks at the key inside; the certificate just has to be well-formed.
        val name = X500Name("CN=Weld")
        val notBefore = Date()
        val notAfter = Date(notBefore.time + TimeUnit.DAYS.toMillis(365L * 30))
        val extensions = CertificateExtensions().apply {
            set("SubjectKeyIdentifier", SubjectKeyIdentifierExtension(KeyIdentifier(pair.public).identifier))
        }
        val info = X509CertInfo().apply {
            set("version", CertificateVersion(2))
            set("serialNumber", CertificateSerialNumber(SecureRandom().nextInt() and Int.MAX_VALUE))
            set("algorithmID", CertificateAlgorithmId(AlgorithmId.get(SIGNATURE_ALGORITHM)))
            set("subject", CertificateSubjectName(name))
            set("key", CertificateX509Key(pair.public))
            set("validity", CertificateValidity(notBefore, notAfter))
            set("issuer", CertificateIssuerName(name))
            set("extensions", extensions)
        }
        val cert = X509CertImpl(info).apply { sign(pair.private, SIGNATURE_ALGORITHM) }
        return pair.private to cert
    }

    private val appContext: Context = context.applicationContext

    companion object {
        private const val TAG = "WeldAdb"
        private const val LOCALHOST = "127.0.0.1"
        private const val SIGNATURE_ALGORITHM = "SHA512withRSA"

        @SuppressLint("StaticFieldLeak") // Holds the application context only.
        @Volatile private var instance: WeldAdb? = null

        @WorkerThread
        fun get(context: Context): WeldAdb =
            instance ?: synchronized(this) {
                instance ?: WeldAdb(context.applicationContext).also { instance = it }
            }

        private fun dir(context: Context): File =
            File(context.noBackupFilesDir, "weld_adb").apply { mkdirs() }

        /** Whether this phone can use the built-in method at all (Wireless debugging is Android 11+). */
        fun isSupported(): Boolean = isWeldAdbSupported()

        /**
         * Switches Wireless debugging on, as the user would in Developer options (a no-op when
         * it already is). There's no reading it first: Android 17 tells apps that Developer
         * options and both kinds of debugging are off, whatever they really are. Needs
         * WRITE_SECURE_SETTINGS, which Weld grants itself over the first connection after pairing.
         * Android only keeps it on while connected to Wi-Fi.
         */
        fun switchWirelessDebuggingOn(context: Context): Boolean = try {
            Settings.Global.putInt(context.contentResolver, ADB_WIFI_ENABLED, 1)
        } catch (t: SecurityException) {
            Log.w(TAG, "Can't switch Wireless debugging on (permission not granted yet)", t)
            false
        }

        private const val ADB_WIFI_ENABLED = "adb_wifi_enabled"
    }
}

/**
 * Whether this phone can use Weld's built-in method at all (Wireless debugging is Android 11+).
 * Outside [WeldAdb], which is Android 11+ only: asking doesn't load that class on older phones.
 */
fun isWeldAdbSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
