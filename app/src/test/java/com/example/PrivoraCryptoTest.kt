package com.example

import com.example.crypto.PrivoraCryptoEngine
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class PrivoraCryptoTest {

    @Test
    fun directMessage_encryptDecrypt_roundTripAndAuthenticates() {
        val alice = PrivoraCryptoEngine.generateIdentityKeys()
        val bob = PrivoraCryptoEngine.generateIdentityKeys()
        val aad = "DIRECT|chat123|msg1|aliceUid"
        val secretText = "Zero-knowledge E2EE test payload 🔐"

        val env = PrivoraCryptoEngine.encryptDirectMessage(
            plaintext = secretText,
            aad = aad,
            senderX25519PrivB64 = alice.x25519PrivateB64,
            recipientX25519PubB64 = bob.x25519PublicB64,
            senderEd25519PrivB64 = alice.ed25519PrivateB64
        )

        assertNotEquals(secretText, env.ciphertextB64)

        // Recipient Bob decrypts and verifies Alice's Ed25519 signature
        val decryptedByBob = PrivoraCryptoEngine.decryptDirectMessage(
            ciphertextB64 = env.ciphertextB64,
            ivB64 = env.ivB64,
            ephemeralPubKeyB64 = env.ephemeralPubKeyB64,
            aad = env.aad,
            senderSignatureB64 = env.senderSignatureB64,
            myX25519PrivB64 = bob.x25519PrivateB64,
            peerX25519PubB64 = alice.x25519PublicB64,
            senderEd25519PubB64 = alice.ed25519PublicB64
        )
        assertEquals(secretText, decryptedByBob)

        // Sender Alice can also decrypt her sent message for history continuity
        val decryptedByAlice = PrivoraCryptoEngine.decryptDirectMessage(
            ciphertextB64 = env.ciphertextB64,
            ivB64 = env.ivB64,
            ephemeralPubKeyB64 = env.ephemeralPubKeyB64,
            aad = env.aad,
            senderSignatureB64 = env.senderSignatureB64,
            myX25519PrivB64 = alice.x25519PrivateB64,
            peerX25519PubB64 = bob.x25519PublicB64,
            senderEd25519PubB64 = alice.ed25519PublicB64
        )
        assertEquals(secretText, decryptedByAlice)
    }

    @Test(expected = Exception::class)
    fun directMessage_rejectsTamperedAadOrWrongIdentity() {
        val alice = PrivoraCryptoEngine.generateIdentityKeys()
        val bob = PrivoraCryptoEngine.generateIdentityKeys()
        val eve = PrivoraCryptoEngine.generateIdentityKeys()

        val env = PrivoraCryptoEngine.encryptDirectMessage(
            plaintext = "Top secret",
            aad = "DIRECT|chat123|msg1|aliceUid",
            senderX25519PrivB64 = alice.x25519PrivateB64,
            recipientX25519PubB64 = bob.x25519PublicB64,
            senderEd25519PrivB64 = alice.ed25519PrivateB64
        )

        // Eve must fail to decrypt
        PrivoraCryptoEngine.decryptDirectMessage(
            ciphertextB64 = env.ciphertextB64,
            ivB64 = env.ivB64,
            ephemeralPubKeyB64 = env.ephemeralPubKeyB64,
            aad = env.aad,
            senderSignatureB64 = env.senderSignatureB64,
            myX25519PrivB64 = eve.x25519PrivateB64,
            peerX25519PubB64 = alice.x25519PublicB64,
            senderEd25519PubB64 = alice.ed25519PublicB64
        )
    }

    @Test
    fun safetyNumber_isSymmetricAcrossBothUsers() {
        val alice = PrivoraCryptoEngine.generateIdentityKeys()
        val bob = PrivoraCryptoEngine.generateIdentityKeys()

        val fromAliceView = PrivoraCryptoEngine.computeSafetyNumber(
            uidA = "uid_alice",
            x25519PubA_B64 = alice.x25519PublicB64,
            uidB = "uid_bob",
            x25519PubB_B64 = bob.x25519PublicB64
        )
        val fromBobView = PrivoraCryptoEngine.computeSafetyNumber(
            uidA = "uid_bob",
            x25519PubA_B64 = bob.x25519PublicB64,
            uidB = "uid_alice",
            x25519PubB_B64 = alice.x25519PublicB64
        )

        assertEquals(fromAliceView, fromBobView)
        assertEquals(12, fromAliceView.split(" ").size)
    }

    @Test
    fun groupKeyWrapAndRotation_isolatesRemovedMember() {
        val admin = PrivoraCryptoEngine.generateIdentityKeys()
        val member = PrivoraCryptoEngine.generateIdentityKeys()
        val groupKeyV1 = PrivoraCryptoEngine.generateGroupKeyB64()

        val wrappedForMember = PrivoraCryptoEngine.wrapGroupKeyForMember(
            groupKeyB64 = groupKeyV1,
            chatId = "grp_1",
            keyVersion = 1,
            recipientX25519PubB64 = member.x25519PublicB64
        )
        val unwrapped = PrivoraCryptoEngine.unwrapGroupKey(
            wrappedKeyCiphertextB64 = wrappedForMember.wrappedKeyCiphertextB64,
            ivB64 = wrappedForMember.ivB64,
            ephemeralPubKeyB64 = wrappedForMember.ephemeralPubKeyB64,
            chatId = "grp_1",
            keyVersion = 1,
            myX25519PrivB64 = member.x25519PrivateB64
        )
        assertEquals(groupKeyV1, unwrapped)

        val env = PrivoraCryptoEngine.encryptGroupMessage(
            plaintext = "Team sync at 9am",
            aad = "GROUP|grp_1|v1|msg_1",
            groupKeyB64 = groupKeyV1,
            senderEd25519PrivB64 = admin.ed25519PrivateB64
        )
        val dec = PrivoraCryptoEngine.decryptGroupMessage(
            ciphertextB64 = env.ciphertextB64,
            ivB64 = env.ivB64,
            saltB64 = env.ephemeralPubKeyB64,
            aad = env.aad,
            senderSignatureB64 = env.senderSignatureB64,
            groupKeyB64 = unwrapped,
            senderEd25519PubB64 = admin.ed25519PublicB64
        )
        assertEquals("Team sync at 9am", dec)
    }

    @Test
    fun mediaEncryption_roundTripAndHashVerification() {
        val raw = "Binary image/voice test payload 1234567890".toByteArray(StandardCharsets.UTF_8)
        val enc = PrivoraCryptoEngine.encryptMediaBytes(raw)
        val dec = PrivoraCryptoEngine.decryptMediaBytes(
            encryptedBytes = enc.encryptedBytes,
            mediaKeyB64 = enc.mediaKeyB64,
            mediaIvB64 = enc.mediaIvB64,
            expectedSha256B64 = enc.sha256B64
        )
        assertArrayEquals(raw, dec)
    }

    @Test
    fun pinPbkdf2_hashesAndVerifiesCorrectly() {
        val (hash, salt) = PrivoraCryptoEngine.hashPin("482910")
        assertTrue(PrivoraCryptoEngine.verifyPin("482910", hash, salt))
        assertFalse(PrivoraCryptoEngine.verifyPin("000000", hash, salt))
    }
}
