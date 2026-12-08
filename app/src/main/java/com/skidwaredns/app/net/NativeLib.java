package com.skidwaredns.app.net;

import android.content.Context;
import android.content.res.AssetManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Shared copy/exec helpers for packed {@code lib*.so} daemons (Tor, i2pd, Xray, Hysteria).
 */
final class NativeLib {

    private NativeLib() {}

    static File resolveSo(Context ctx, String soName, String privateDir, String destName) {
        if (ctx == null) return null;
        File packed = new File(ctx.getApplicationInfo().nativeLibraryDir, soName);
        if (!packed.exists()) return null;
        File dest = new File(ctx.getDir(privateDir, Context.MODE_PRIVATE), destName);
        try {
            if (!dest.exists() || dest.length() != packed.length()) {
                copyFile(packed, dest);
            }
            dest.setReadable(true, true);
            dest.setExecutable(true, true);
            if (dest.exists() && dest.canExecute()) return dest;
        } catch (Exception ignored) {}
        if (packed.canExecute()) return packed;
        return packed.exists() ? packed : null;
    }

    static boolean isAlive(Process p) {
        if (p == null) return false;
        try {
            p.exitValue();
            return false;
        } catch (IllegalThreadStateException running) {
            return true;
        }
    }

    static void destroyQuiet(Process p) {
        if (p == null) return;
        try { p.destroy(); } catch (Exception ignored) {}
        try { Thread.sleep(200); } catch (InterruptedException ignored) {}
        try { p.destroy(); } catch (Exception ignored) {}
    }

    static void copyFile(File src, File dst) throws Exception {
        FileInputStream in = new FileInputStream(src);
        try {
            copyStream(in, dst);
        } finally {
            in.close();
        }
    }

    static void copyStream(InputStream in, File dst) throws Exception {
        File parent = dst.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        FileOutputStream out = new FileOutputStream(dst);
        try {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
        } finally {
            out.close();
        }
    }

    static void copyAssetFile(Context ctx, String assetPath, File dest) {
        if (ctx == null || assetPath == null || dest == null) return;
        if (dest.exists() && dest.length() > 0) return;
        try {
            InputStream in = ctx.getAssets().open(assetPath);
            try {
                copyStream(in, dest);
            } finally {
                in.close();
            }
        } catch (Exception ignored) {}
    }

    static void copyAssetTree(Context ctx, String assetPath, File destDir) {
        if (ctx == null || assetPath == null || destDir == null) return;
        AssetManager am = ctx.getAssets();
        try {
            String[] kids = am.list(assetPath);
            if (kids != null && kids.length > 0) {
                if (!destDir.exists() && !destDir.mkdirs()) return;
                for (int i = 0; i < kids.length; i++) {
                    copyAssetTree(ctx, assetPath + "/" + kids[i], new File(destDir, kids[i]));
                }
                return;
            }
        } catch (Exception ignored) {}
        try {
            InputStream in = am.open(assetPath);
            try {
                copyStream(in, destDir);
            } finally {
                in.close();
            }
        } catch (Exception ignored) {}
    }

    static void writeUtf8(File f, String body) throws Exception {
        File parent = f.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        FileOutputStream out = new FileOutputStream(f);
        try {
            out.write(body.getBytes("UTF-8"));
            out.flush();
        } finally {
            out.close();
        }
    }
}
