package com.juni.nejuni;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import javax.crypto.BadPaddingException;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Passphrase encryption for the full backup. Pure Java, no libraries.
 * File layout: "JUNIBAK1" | iterations (4 bytes) | salt (16) | iv (12) | AES-256-GCM(gzip(data)).
 * The key comes from PBKDF2-HMAC-SHA256; the header is authenticated, so any change to the file,
 * or a wrong passphrase, makes decryption fail instead of returning garbage.
 */
final class BackupCrypto {
    static final int MIN_PASS = 8;
    static final int ITERATIONS = 600000;
    private static final byte[] MAGIC = {'J', 'U', 'N', 'I', 'B', 'A', 'K', '1'};
    private static final int SALT_LEN = 16;
    private static final int IV_LEN = 12;
    private static final int TAG_BITS = 128;
    private static final int HEADER_LEN = 8 + 4 + SALT_LEN;
    private static final int MIN_ITER = 10000;
    private static final int MAX_ITER = 5000000;
    private static final int MAX_PLAIN = 128 * 1024 * 1024;

    static final class WrongPassphraseException extends Exception {
        WrongPassphraseException() {
            super("Wrong passphrase, or the file is damaged");
        }
    }

    private BackupCrypto() {
    }

    static boolean looksLikeBackup(byte[] f) {
        if (f == null || f.length < HEADER_LEN + IV_LEN + 16) return false;
        for (int i = 0; i < MAGIC.length; i++) {
            if (f[i] != MAGIC[i]) return false;
        }
        return true;
    }

    static byte[] encrypt(byte[] plain, char[] pass) throws Exception {
        SecureRandom rnd = new SecureRandom();
        byte[] salt = new byte[SALT_LEN];
        byte[] iv = new byte[IV_LEN];
        rnd.nextBytes(salt);
        rnd.nextBytes(iv);
        byte[] header = header(ITERATIONS, salt);
        byte[] key = derive(pass, salt, ITERATIONS);
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            c.updateAAD(header);
            byte[] ct = c.doFinal(gzip(plain));
            return ByteBuffer.allocate(header.length + IV_LEN + ct.length).put(header).put(iv).put(ct).array();
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }

    static byte[] decrypt(byte[] file, char[] pass) throws Exception {
        if (!looksLikeBackup(file)) throw new IOException("Not an encrypted juni backup");
        ByteBuffer b = ByteBuffer.wrap(file);
        b.position(MAGIC.length);
        int iter = b.getInt();
        if (iter < MIN_ITER || iter > MAX_ITER) throw new IOException("Unsupported backup settings");
        byte[] salt = new byte[SALT_LEN];
        byte[] iv = new byte[IV_LEN];
        b.get(salt);
        b.get(iv);
        byte[] ct = new byte[b.remaining()];
        b.get(ct);
        byte[] key = derive(pass, salt, iter);
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            c.updateAAD(header(iter, salt));
            byte[] gz;
            try {
                gz = c.doFinal(ct);
            } catch (BadPaddingException e) {          // includes AEADBadTagException
                throw new WrongPassphraseException();
            }
            return gunzip(gz);
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }

    private static byte[] header(int iter, byte[] salt) {
        return ByteBuffer.allocate(HEADER_LEN).put(MAGIC).putInt(iter).put(salt).array();
    }

    private static byte[] derive(char[] pass, byte[] salt, int iter) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(pass, salt, iter, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    private static byte[] gzip(byte[] d) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try (GZIPOutputStream z = new GZIPOutputStream(bo)) {
            z.write(d);
        }
        return bo.toByteArray();
    }

    private static byte[] gunzip(byte[] d) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(d))) {
            byte[] buf = new byte[16384];
            int n, total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_PLAIN) throw new IOException("Backup is too large");
                bo.write(buf, 0, n);
            }
        }
        return bo.toByteArray();
    }
}
