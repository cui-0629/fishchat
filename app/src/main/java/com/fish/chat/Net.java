package com.fish.chat;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Map;

public final class Net {

    public interface Sink {
        /** 返回 false 停止读取。 */
        boolean onLine(String line);
    }

    private static HttpURLConnection open(String url, String method, Map<String, String> headers) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(12000);
        c.setReadTimeout(90000);
        c.setRequestProperty("Accept-Encoding", "identity");
        if (headers != null) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                c.setRequestProperty(e.getKey(), e.getValue());
            }
        }
        return c;
    }

    public static String get(String url, Map<String, String> h) throws IOException {
        HttpURLConnection c = open(url, "GET", h);
        int code = c.getResponseCode();
        InputStream in = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
        String body = readAll(in);
        c.disconnect();
        if (code < 200 || code >= 300) throw new IOException("HTTP " + code + " " + brief(body));
        return body;
    }

    public static String postJson(String url, Map<String, String> h, String body) throws IOException {
        HttpURLConnection c = open(url, "POST", h);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        OutputStream os = c.getOutputStream();
        os.write(body.getBytes("UTF-8"));
        os.flush();
        os.close();
        int code = c.getResponseCode();
        InputStream in = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
        String text = readAll(in);
        c.disconnect();
        if (code < 200 || code >= 300) throw new IOException("HTTP " + code + " " + brief(text));
        return text;
    }

    /** POST JSON 并按行读取 SSE 流。 */
    public static void postJsonStream(String url, Map<String, String> h, String body, Sink sink) throws IOException {
        HttpURLConnection c = open(url, "POST", h);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        c.setRequestProperty("Accept", "text/event-stream");
        OutputStream os = c.getOutputStream();
        os.write(body.getBytes("UTF-8"));
        os.flush();
        os.close();
        int code = c.getResponseCode();
        if (code < 200 || code >= 300) {
            String t = readAll(c.getErrorStream());
            c.disconnect();
            throw new IOException("HTTP " + code + " " + brief(t));
        }
        InputStream in = c.getInputStream();
        java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(in, "UTF-8"));
        String line;
        int count = 0;
        while ((line = r.readLine()) != null) {
            count++;
            if (!sink.onLine(line)) break;
        }
        android.util.Log.d("fishsse", "stream end, lines=" + count);
        try { r.close(); } catch (Exception ignore) { }
        c.disconnect();
    }

    public static String postMultipart(String url, Map<String, String> h, String field,
                                       File file, String mime, String fileName) throws IOException {
        String boundary = "----fishwatch" + System.currentTimeMillis();
        HttpURLConnection c = open(url, "POST", h);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        OutputStream os = c.getOutputStream();
        StringBuilder head = new StringBuilder();
        head.append("--").append(boundary).append("\r\n");
        head.append("Content-Disposition: form-data; name=\"").append(field)
                .append("\"; filename=\"").append(fileName).append("\"\r\n");
        head.append("Content-Type: ").append(mime).append("\r\n\r\n");
        os.write(head.toString().getBytes("UTF-8"));
        FileInputStream fis = new FileInputStream(file);
        byte[] b = new byte[8192];
        int n;
        while ((n = fis.read(b)) > 0) os.write(b, 0, n);
        fis.close();
        os.write(("\r\n--" + boundary + "--\r\n").getBytes("UTF-8"));
        os.flush();
        os.close();
        int code = c.getResponseCode();
        InputStream in = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
        String text = readAll(in);
        c.disconnect();
        if (code < 200 || code >= 300) throw new IOException("HTTP " + code + " " + brief(text));
        return text;
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[4096];
        int n;
        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        in.close();
        return new String(bo.toByteArray(), "UTF-8");
    }

    private static String brief(String s) {
        if (s == null) return "";
        s = s.replace('\n', ' ').trim();
        return s.length() > 140 ? s.substring(0, 140) : s;
    }
}
