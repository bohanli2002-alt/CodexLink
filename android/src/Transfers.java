package local.codexlink.universal;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.webkit.CookieManager;
import android.webkit.MimeTypeMap;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.widget.Toast;

import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;

/** User-selected content URIs only; no storage permission or private cache files. */
public final class Transfers {
    private static final int PICK_FILES = 0x4c31;
    private static final int SAVE_FILE = 0x4c32;
    private static final int MAX_FILES = 64;
    private final Activity activity;
    private final ExecutorService workers = Executors.newFixedThreadPool(2);
    private ValueCallback<Uri[]> uploadCallback;
    private boolean multiple;
    private boolean photosOnly;
    private String pendingSave;
    private boolean downloading;
    private volatile boolean closed;
    private volatile Future<?> uploadTask;
    private volatile Future<?> downloadTask;
    private volatile HttpURLConnection activeConnection;
    private volatile InputStream activeInput;
    private volatile OutputStream activeOutput;

    public Transfers(Activity activity) {
        this.activity = activity;
    }

    public boolean choose(ValueCallback<Uri[]> callback, WebChromeClient.FileChooserParams params) {
        cancelUpload();
        if (closed || callback == null) {
            if (callback != null) callback.onReceiveValue(null);
            return true;
        }
        uploadCallback = callback;
        int mode = params == null ? WebChromeClient.FileChooserParams.MODE_OPEN : params.getMode();
        if (mode != WebChromeClient.FileChooserParams.MODE_OPEN
                && mode != WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
            finishUpload(callback, null);
            toast("请选择要上传的图片或文档。");
            return true;
        }
        multiple = mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE;
        String[] accepts = mimeTypes(params == null ? null : params.getAcceptTypes());
        photosOnly = accepts.length == 1 && "image/*".equals(accepts[0]);
        if (photosOnly && Build.VERSION.SDK_INT >= 33) {
            try {
                Intent photos = new Intent(MediaStore.ACTION_PICK_IMAGES);
                photos.setType("image/*");
                if (multiple) photos.putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX,
                    Math.min(8, MediaStore.getPickImagesMaxLimit()));
                activity.startActivityForResult(photos, PICK_FILES);
                return true;
            } catch (RuntimeException unavailable) {
                // On devices without the photo picker, open an images-only file picker.
            }
        }
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        picker.addCategory(Intent.CATEGORY_OPENABLE);
        picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        picker.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple);
        picker.setType(accepts.length == 1 ? accepts[0] : "*/*");
        if (accepts.length > 1) picker.putExtra(Intent.EXTRA_MIME_TYPES, accepts);
        try {
            activity.startActivityForResult(picker, PICK_FILES);
        } catch (RuntimeException e) {
            finishUpload(callback, null);
            toast("无法打开系统文件选择器。");
        }
        return true;
    }

    public void save(String url) {
        if (closed) return;
        if (!Portal.download(url)) {
            toast("仅支持下载本站明确提供的文件。");
            return;
        }
        if (pendingSave != null || downloading) {
            toast("已有下载操作，请先完成或取消。");
            return;
        }
        pendingSave = url;
        Intent picker = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        picker.addCategory(Intent.CATEGORY_OPENABLE);
        picker.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        picker.setType("application/octet-stream");
        picker.putExtra(Intent.EXTRA_TITLE, fileName(url));
        try {
            activity.startActivityForResult(picker, SAVE_FILE);
        } catch (RuntimeException e) {
            pendingSave = null;
            toast("无法打开系统保存位置选择器。");
        }
    }

    public void result(int requestCode, int resultCode, Intent data) {
        if (requestCode == PICK_FILES) {
            final ValueCallback<Uri[]> callback = uploadCallback;
            if (callback == null) return;
            if (closed || resultCode != Activity.RESULT_OK || data == null) {
                finishUpload(callback, null);
                return;
            }
            final ArrayList<Uri> selected = new ArrayList<Uri>();
            final boolean images = photosOnly;
            try {
                LinkedHashSet<Uri> unique = new LinkedHashSet<Uri>();
                ClipData clip = data.getClipData();
                if (clip != null) {
                    if (clip.getItemCount() > MAX_FILES) throw new IOException();
                    for (int index = 0; index < clip.getItemCount(); index++) unique.add(clip.getItemAt(index).getUri());
                }
                if (data.getData() != null) unique.add(data.getData());
                if (images && unique.size() > 8) {
                    finishUpload(callback, null);
                    toast("每条消息最多添加 8 张照片。");
                    return;
                }
                if (unique.isEmpty() || unique.size() > MAX_FILES || (!multiple && unique.size() != 1)) throw new IOException();
                for (Uri uri : unique) {
                    if (!contentUri(uri)) throw new IOException();
                    selected.add(uri);
                }
                uploadTask = workers.submit(new Runnable() {
                    @Override public void run() {
                        Uri[] result = null;
                        boolean failed = false;
                        try {
                            for (Uri uri : selected) {
                                if (closed || Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                                String mime = activity.getContentResolver().getType(uri);
                                if ("vnd.android.document/directory".equals(mime)) throw new IOException();
                                if (images && mime != null && !mime.startsWith("image/")) throw new IOException();
                                // Opening the selected provider verifies the temporary user grant;
                                // do not copy it, inspect its path, or persist URI permissions.
                                try (AssetFileDescriptor descriptor = activity.getContentResolver().openAssetFileDescriptor(uri, "r")) {
                                    if (descriptor == null) throw new IOException();
                                }
                            }
                            result = selected.toArray(new Uri[selected.size()]);
                        } catch (IOException | RuntimeException e) {
                            failed = true;
                        }
                        final Uri[] answer = result;
                        final boolean showFailure = failed;
                        activity.runOnUiThread(new Runnable() {
                            @Override public void run() {
                                if (uploadCallback != callback || closed) return;
                                finishUpload(callback, answer);
                                if (showFailure) toast("所选文件无法读取，请重新选择图片或文档。");
                            }
                        });
                    }
                });
            } catch (IOException | RuntimeException e) {
                finishUpload(callback, null);
                toast("请选择可读取的图片或文档，一次最多 64 个。");
            }
        } else if (requestCode == SAVE_FILE) {
            final String url = pendingSave;
            pendingSave = null;
            if (closed || resultCode != Activity.RESULT_OK || data == null || url == null) return;
            final Uri destination = data.getData();
            if (!contentUri(destination) || !Portal.download(url)) {
                toast("保存位置无效，请重新选择。");
                return;
            }
            downloading = true;
            try {
                downloadTask = workers.submit(new Runnable() {
                    @Override public void run() { transfer(url, destination); }
                });
            } catch (RejectedExecutionException e) {
                downloading = false;
                toast("下载未开始，请重试。");
            }
        }
    }

    private void transfer(String url, Uri destination) {
        String message = "文件已保存。";
        HttpURLConnection connection = null;
        try {
            if (closed || !Portal.download(url)) throw new IOException();
            URL target = new URL(url);
            if (!"http".equalsIgnoreCase(target.getProtocol()) && !"https".equalsIgnoreCase(target.getProtocol())) throw new IOException();
            if (target.getUserInfo() != null) throw new IOException();
            connection = (HttpURLConnection) target.openConnection();
            activeConnection = connection;
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.setUseCaches(false);
            connection.setRequestMethod("GET");
            connection.setRequestProperty("Cache-Control", "no-store");
            connection.setRequestProperty("Pragma", "no-cache");
            connection.setRequestProperty("Accept-Encoding", "identity");
            String cookie = CookieManager.getInstance().getCookie(url);
            if (cookie != null && !cookie.isEmpty()) connection.setRequestProperty("Cookie", cookie);
            if (closed || Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            int status = connection.getResponseCode();
            if (status == HttpURLConnection.HTTP_UNAUTHORIZED || status == HttpURLConnection.HTTP_FORBIDDEN) {
                message = "登录已失效，请返回页面重新登录后下载。";
                throw new IOException();
            }
            if (status >= 300 && status < 400) {
                message = "下载发生重定向，已停止。请在页面确认后重试。";
                throw new IOException();
            }
            if (status != HttpURLConnection.HTTP_OK) throw new IOException();
            if (closed || Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            long expected = connection.getContentLengthLong();
            try (InputStream input = connection.getInputStream();
                 OutputStream output = activity.getContentResolver().openOutputStream(destination, "w")) {
                if (output == null) throw new IOException();
                activeInput = input;
                activeOutput = output;
                byte[] buffer = new byte[64 * 1024];
                long written = 0;
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (closed || Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                    output.write(buffer, 0, count);
                    written += count;
                }
                if (expected >= 0 && written != expected) throw new IOException();
                output.flush();
            }
        } catch (IOException | RuntimeException e) {
            if ("文件已保存。".equals(message)) message = "下载失败，请检查连接后重试。已创建的文件可能不完整。";
        } finally {
            activeInput = null;
            activeOutput = null;
            activeConnection = null;
            if (connection != null) connection.disconnect();
            final String notice = message;
            activity.runOnUiThread(new Runnable() {
                @Override public void run() {
                    downloading = false;
                    if (!closed) toast(notice);
                }
            });
        }
    }

    public boolean busy() { return downloading || pendingSave != null || uploadCallback != null; }

    public void close() {
        closed = true;
        pendingSave = null;
        cancelUpload();
        Future<?> task = downloadTask;
        if (task != null) task.cancel(true);
        HttpURLConnection connection = activeConnection;
        if (connection != null) connection.disconnect();
        InputStream input = activeInput;
        OutputStream output = activeOutput;
        try { if (input != null) input.close(); } catch (IOException ignored) {}
        try { if (output != null) output.close(); } catch (IOException ignored) {}
        workers.shutdownNow();
    }

    private void cancelUpload() {
        Future<?> task = uploadTask;
        if (task != null) task.cancel(true);
        uploadTask = null;
        ValueCallback<Uri[]> callback = uploadCallback;
        uploadCallback = null;
        if (callback != null) {
            try { callback.onReceiveValue(null); } catch (RuntimeException ignored) {}
        }
    }

    private void finishUpload(ValueCallback<Uri[]> callback, Uri[] values) {
        if (uploadCallback != callback) return;
        uploadCallback = null;
        try { callback.onReceiveValue(values); } catch (RuntimeException ignored) {}
    }

    private static boolean contentUri(Uri uri) {
        return uri != null && "content".equalsIgnoreCase(uri.getScheme())
            && uri.getAuthority() != null && !uri.getAuthority().isEmpty();
    }

    private static String[] mimeTypes(String[] values) {
        LinkedHashSet<String> types = new LinkedHashSet<String>();
        if (values != null) for (String value : values) {
            if (value == null) continue;
            for (String part : value.split(",")) {
                if (part.length() > 160) continue;
                String type = part.trim().toLowerCase(Locale.US);
                if (type.startsWith(".")) type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(type.substring(1));
                if (type != null && ("*/*".equals(type) || type.matches("[a-z0-9!#$&^_.+-]+/(\\*|[a-z0-9!#$&^_.+-]+)"))) types.add(type);
                if (types.size() >= 32) break;
            }
            if (types.size() >= 32) break;
        }
        if (types.isEmpty() || types.contains("*/*")) return new String[] { "*/*" };
        return types.toArray(new String[types.size()]);
    }

    private static String fileName(String url) {
        try {
            String source = Uri.parse(url).getQueryParameter("path");
            if (source != null) {
                int slash = Math.max(source.lastIndexOf('/'), source.lastIndexOf('\\'));
                String name = source.substring(slash + 1).replaceAll("[\\p{Cntrl}<>:\"/\\\\|?*\\u202A-\\u202E\\u2066-\\u2069]", "_").trim();
                if (!name.isEmpty() && !".".equals(name) && !"..".equals(name)) return name.length() <= 160 ? name : name.substring(0, 140);
            }
        } catch (RuntimeException ignored) {}
        return "Codex下载文件";
    }

    private void toast(final String message) {
        activity.runOnUiThread(new Runnable() {
            @Override public void run() {
                if (!closed && !activity.isFinishing() && !activity.isDestroyed()) Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
            }
        });
    }
}
