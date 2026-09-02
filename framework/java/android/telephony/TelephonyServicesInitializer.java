/*
 * Copyright (C) 2025 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package android.telephony;

import android.annotation.FlaggedApi;
import android.annotation.NonNull;
import android.annotation.SuppressLint;
import android.annotation.SystemApi;
import android.app.SystemServiceRegistry;
import android.content.Context;
import android.os.Build;
import android.util.Log;

import com.android.internal.telephony.PhoneNumberManagerService;

import dalvik.system.PathClassLoader;

import java.io.File;
import java.lang.reflect.Method;

/**
 * Initializes framework telephony services.
 *
 * <p>This class provides methods to initialize and register telephony-related services.
 * It is primarily used during the system startup process.
 */
@SystemApi(client = SystemApi.Client.MODULE_LIBRARIES)
@FlaggedApi(com.android.telephony.flags.Flags.FLAG_PHONE_NUMBER_PARSING_API)
public final class TelephonyServicesInitializer {
    private static PhoneNumberManagerService sPhoneNumberManagerService;
    private static Object sOnsServiceInstance;
    private static final String TAG = "TelephonyServicesInitializer";

    private static final String ONS_JAR_PATH =
            "/apex/com.android.telephonycore/javalib/ons-lib.jar";
    private static final String ONS_CLASS_NAME =
            "com.android.internal.telephony.ons.OpportunisticNetworkService";

    /** Prevent instantiation. */
    private TelephonyServicesInitializer() {}

    /**
     * Initializes telephony services. This method should be called during the phone process
     * startup.
     */
    public static void initialize() {
        try {
            if (sPhoneNumberManagerService == null) {
                sPhoneNumberManagerService = new PhoneNumberManagerService();
            } else {
                Log.w(TAG, "PhoneNumberManagerService is already initialized.");
            }
        } catch (Throwable t) {
            Log.e(TAG, "Error while initializing PhoneNumberManagerService: " + t);
        }
    }

    /**
     * Initializes telephony services with the given context. This method should be called
     * during the phone process startup.
     * @param context The context.
     */
    @FlaggedApi(com.android.telephony.flags.Flags.FLAG_SUPPORT_GET_PHONE_NUMBER_TS43)
    public static void initialize(@NonNull Context context) {
        try {
            if (sPhoneNumberManagerService == null) {
                sPhoneNumberManagerService = new PhoneNumberManagerService(context);
            } else {
                Log.w(TAG, "PhoneNumberManagerService is already initialized.");
            }
        } catch (Throwable t) {
            Log.e(TAG, "Error while initializing PhoneNumberManagerService: " + t);
        }
        if (shouldRegisterOns()) {
            initializeOns(context);
        }
    }

    private static synchronized void initializeOns(Context context) {
        try {
            if (sOnsServiceInstance != null) {
                Log.w(TAG, "OpportunisticNetworkService is already initialized.");
                return;
            }
            File file = new File(ONS_JAR_PATH);
            if (!file.exists()) {
                Log.e(TAG, "ONS jar not found in APEX");
                return;
            }

            ClassLoader parentClassLoader = TelephonyServicesInitializer.class.getClassLoader();
            PathClassLoader classLoader = new PathClassLoader(ONS_JAR_PATH, parentClassLoader);

            Class<?> clazz = classLoader.loadClass(ONS_CLASS_NAME);
            Method method = clazz.getMethod("initialize", Context.class);
            sOnsServiceInstance = method.invoke(null, context);
            Log.i(
                    TAG,
                    "OpportunisticNetworkService initialized successfully via reflection: "
                            + sOnsServiceInstance);
        } catch (Throwable t) {
            Log.e(TAG, "Error while initializing ONS via reflection: " + t);
        }
    }

    /**
     * Called by {@link SystemServiceRegistry}'s static initializer and registers
     * {@link PhoneNumberManager} to {@link Context}, so that {@link Context#getSystemService} can
     * return it.
     *
     * <p>If this is called from other places, it throws a {@link IllegalStateException}.
     *
     */
    @SuppressLint("NewApi")
    public static void registerServiceWrappers() {
        SystemServiceRegistry.registerContextAwareService(
                Context.TELEPHONY_PHONE_NUMBER_SERVICE,
                PhoneNumberManager.class, PhoneNumberManager::new);

        if (shouldRegisterOns() && com.android.telephony.flags.Flags.enableOnsMainlineApi()) {
            SystemServiceRegistry.registerContextAwareService(
                    Context.TELEPHONY_ONS_SERVICE,
                    OpportunisticNetworkManager.class, OpportunisticNetworkManager::new);
        }
    }



    private static boolean shouldRegisterOns() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN) {
            return false;
        }
        return Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.CINNAMON_BUN_2
                && com.android.internal.telephony.flags.Flags.useOnsMainline();
    }
}
