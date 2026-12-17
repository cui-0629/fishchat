package com.fish.chat;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** 16k / 16bit / 单声道录音，直接落成 WAV。 */
public class Recorder {

    public static final int RATE = 16000;
    private static final int MAX_BYTES = RATE * 2 * 40; // 40 秒上限

    private AudioRecord ar;
    private Thread worker;
    private volatile boolean running;
    private ByteArrayOutputStream buf;
    private File out;

    public boolean start(File outFile) {
        out = outFile;
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) min = 4096;
        try {
            ar = new AudioRecord(MediaRecorder.AudioSource.MIC, RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, min * 4);
        } catch (Exception e) {
            ar = null;
        }
        if (ar == null || ar.getState() != AudioRecord.STATE_INITIALIZED) {
            release();
            return false;
        }
        buf = new ByteArrayOutputStream(32000 * 6);
        try {
            ar.startRecording();
        } catch (Exception e) {
            release();
            return false;
        }
        running = true;
        worker = new Thread(new Runnable() {
            public void run() {
                byte[] b = new byte[3200];
                while (running) {
                    int n;
                    try {
                        n = ar.read(b, 0, b.length);
                    } catch (Exception e) {
                        break;
                    }
                    if (n > 0) {
                        buf.write(b, 0, n);
                        if (buf.size() >= MAX_BYTES) break;
                    }
                }
            }
        }, "rec");
        worker.start();
        return true;
    }

    public File stop() {
        running = false;
        Thread w = worker;
        if (w != null) {
            try { w.join(600); } catch (Exception ignore) { }
        }
        worker = null;
        try {
            if (ar != null) ar.stop();
        } catch (Exception ignore) { }
        release();
        if (buf == null) return null;
        byte[] pcm = buf.toByteArray();
        buf = null;
        try {
            writeWav(out, pcm);
        } catch (Exception e) {
            return null;
        }
        return out;
    }

    public void cancel() {
        running = false;
        Thread w = worker;
        if (w != null) {
            try { w.join(300); } catch (Exception ignore) { }
        }
        worker = null;
        try {
            if (ar != null) ar.stop();
        } catch (Exception ignore) { }
        release();
        buf = null;
    }

    private void release() {
        try {
            if (ar != null) ar.release();
        } catch (Exception ignore) { }
        ar = null;
    }

    private static void writeWav(File f, byte[] pcm) throws IOException {
        int byteRate = RATE * 1 * 16 / 8;
        FileOutputStream fos = new FileOutputStream(f);
        try {
            fos.write(new byte[]{'R', 'I', 'F', 'F'});
            fos.write(le32(36 + pcm.length));
            fos.write(new byte[]{'W', 'A', 'V', 'E', 'f', 'm', 't', ' '});
            fos.write(le32(16));
            fos.write(le16(1));
            fos.write(le16(1));
            fos.write(le32(RATE));
            fos.write(le32(byteRate));
            fos.write(le16(2));
            fos.write(le16(16));
            fos.write(new byte[]{'d', 'a', 't', 'a'});
            fos.write(le32(pcm.length));
            fos.write(pcm);
        } finally {
            try { fos.close(); } catch (Exception ignore) { }
        }
    }

    private static byte[] le32(int v) {
        return new byte[]{(byte) (v & 0xff), (byte) ((v >> 8) & 0xff), (byte) ((v >> 16) & 0xff), (byte) ((v >> 24) & 0xff)};
    }

    private static byte[] le16(int v) {
        return new byte[]{(byte) (v & 0xff), (byte) ((v >> 8) & 0xff)};
    }
}
