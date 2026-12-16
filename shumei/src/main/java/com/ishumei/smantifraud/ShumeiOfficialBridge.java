package com.ishumei.smantifraud;

import android.content.Context;
import dalvik.system.PathClassLoader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Loads the official `shumei.dex` runtime alongside `libsmsdk.so` from nativeLibraryDir
 * and invokes `SmAntiFraud.create` with the same options as DeepSeek 2.10.1 (`dia.java`).
 */
public final class ShumeiOfficialBridge {
    public interface InitListener {
        void onDeviceId(String deviceId);
        void onError(int code, String detail);
    }

    private static final Object LOCK = new Object();
    private static volatile ClassLoader sdkLoader;
    private static volatile Class<?> smAntiFraudClass;
    private static volatile boolean initialized;
    private static volatile String lastStatus = "";

    private ShumeiOfficialBridge() {}

    public static boolean initialize(
            Context context,
            String organization,
            String publicKey,
            String hostUrl,
            InitListener listener
    ) {
        synchronized (LOCK) {
            try {
                Context appContext = context.getApplicationContext();
                if (sdkLoader == null) {
                    File dexFile = stageDex(appContext);
                    StringBuilder libPaths = new StringBuilder();
                    String nativeDir = appContext.getApplicationInfo().nativeLibraryDir;
                    if (nativeDir != null && !nativeDir.isEmpty()) {
                        libPaths.append(nativeDir);
                    }
                    String sourceDir = appContext.getApplicationInfo().sourceDir;
                    if (sourceDir != null && !sourceDir.isEmpty()) {
                        for (String abi : android.os.Build.SUPPORTED_ABIS) {
                            if (libPaths.length() > 0) libPaths.append(File.pathSeparator);
                            libPaths.append(sourceDir).append("!/lib/").append(abi);
                        }
                    }
                    sdkLoader = new PathClassLoader(
                            dexFile.getAbsolutePath(),
                            libPaths.toString(),
                            ShumeiOfficialBridge.class.getClassLoader()
                    );
                    smAntiFraudClass = Class.forName("com.ishumei.smantifraud.SmAntiFraud", true, sdkLoader);
                }

                if (initialized) {
                    String current = currentDeviceIdOrNull();
                    if (current != null && listener != null) listener.onDeviceId(current);
                    return true;
                }

                Class<?> optionClass = Class.forName("com.ishumei.smantifraud.SmAntiFraud$SmOption", true, sdkLoader);
                Object option = optionClass.getDeclaredConstructor().newInstance();

                optionClass.getMethod("setOrganization", String.class).invoke(option, organization);
                optionClass.getMethod("setPublicKey", String.class).invoke(option, publicKey);
                optionClass.getMethod("setAppId", String.class).invoke(option, "default");
                optionClass.getMethod("setUsingHttps", boolean.class).invoke(option, true);

                if (hostUrl != null && !hostUrl.isEmpty()) {
                    String cleanHost = hostUrl.endsWith("/") ? hostUrl.substring(0, hostUrl.length() - 1) : hostUrl;
                    optionClass.getMethod("setUrl", String.class).invoke(option, cleanHost + "/deviceprofile/v4");
                    optionClass.getMethod("setConfUrl", String.class).invoke(option, cleanHost + "/v3/cloudconf");
                }

                Class<?> fieldsClass = Class.forName("com.ishumei.smantifraud.l111l1111llIl", true, sdkLoader);
                String f1 = (String) fieldsClass.getField("l11l1111I1ll").get(null);
                String f2 = (String) fieldsClass.getField("l11l1111I1l").get(null);
                String f3 = (String) fieldsClass.getField("l11l111ll11l").get(null);
                optionClass.getMethod("setNotCollect", Set.class)
                        .invoke(option, new HashSet<>(Arrays.asList(f1, f2, f3)));

                Class<?> cbClass = Class.forName("com.ishumei.smantifraud.SmAntiFraud$IServerSmidCallback", true, sdkLoader);
                Object cbProxy = Proxy.newProxyInstance(sdkLoader, new Class<?>[]{cbClass}, (proxy, method, args) -> {
                    if ("onSuccess".equals(method.getName()) && args != null && args.length > 0) {
                        String id = String.valueOf(args[0]);
                        lastStatus = "ok";
                        if (listener != null) listener.onDeviceId(id);
                    } else if ("onError".equals(method.getName()) && args != null && args.length > 0) {
                        int code = ((Integer) args[0]).intValue();
                        lastStatus = "callback error " + code;
                        if (listener != null) listener.onError(code, lastStatus);
                    }
                    return null;
                });

                smAntiFraudClass.getMethod("registerServerIdCallback", cbClass).invoke(null, cbProxy);
                Method createMethod = smAntiFraudClass.getMethod("create", Context.class, optionClass);
                boolean ok = Boolean.TRUE.equals(createMethod.invoke(null, appContext, option));
                initialized = ok;
                if (!ok) {
                    lastStatus = "SmAntiFraud.create returned false";
                    if (listener != null) listener.onError(-1, lastStatus);
                }
                return ok;
            } catch (Throwable t) {
                lastStatus = t.getClass().getSimpleName() + ": " + t.getMessage();
                if (listener != null) listener.onError(-2, lastStatus);
                return false;
            }
        }
    }

    public static String currentDeviceIdOrNull() {
        Class<?> cls = smAntiFraudClass;
        if (cls == null) return null;
        try {
            Object raw = cls.getMethod("getDeviceId").invoke(null);
            if (raw instanceof String id) {
                // SmAntiFraud returns "D" + base64(error) when initialization or SMSDK fails.
                if (!id.isEmpty() && !id.startsWith("D")) {
                    return id;
                }
                if (id.startsWith("D")) {
                    lastStatus = "SDK diagnostic payload (" + id.length() + " chars)";
                }
            }
        } catch (Throwable t) {
            lastStatus = t.getClass().getSimpleName() + ": " + t.getMessage();
        }
        return null;
    }

    public static String lastStatus() {
        return lastStatus;
    }

    private static File stageDex(Context context) throws Exception {
        File outFile = new File(context.getCodeCacheDir(), "shumei_3143.dex");
        if (outFile.exists()) {
            outFile.setWritable(true);
        }
        try (InputStream in = context.getAssets().open("shumei.dex");
             FileOutputStream out = new FileOutputStream(outFile, false)) {
            byte[] buf = new byte[8192];
            int read;
            while ((read = in.read(buf)) != -1) {
                out.write(buf, 0, read);
            }
        }
        outFile.setReadOnly();
        return outFile;
    }
}
