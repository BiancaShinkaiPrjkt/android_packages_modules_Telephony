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
package com.android.telephony.module.tests;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.telephony.OpportunisticNetworkManager;
import android.telephony.TelephonyServicesInitializer;

import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import com.android.internal.telephony.flags.Flags;

import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;

@RunWith(AndroidJUnit4.class)
public class TelephonyServicesInitializerCtsTest {
    private static final String TELEPHONY_ONS_SERVICE = "ions";

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private Context mContext;

    @BeforeClass
    public static void beforeClass() throws Exception {
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity();
    }

    @AfterClass
    public static void afterClass() throws Exception {
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .dropShellPermissionIdentity();
    }

    @Before
    public void setUp() throws Exception {
        mContext = InstrumentationRegistry.getInstrumentation().getContext();
        PackageManager packageManager = mContext.getPackageManager();
        assumeTrue(packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY));
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.CINNAMON_BUN)
    @RequiresFlagsEnabled("com.android.telephony.flags.support_get_phone_number_ts43")
    public void testInitializeWithContext_initializesService() {
        try {
            // 1. Call the new initialize method.
            TelephonyServicesInitializer.initialize(mContext);

            // 2. Use reflection to check if the internal service is initialized.
            //    This approach, while depending on internal implementation, is one
            //    of the effective ways to verify the initialization of a static method.
            Field serviceField = TelephonyServicesInitializer.class.getDeclaredField(
                    "sPhoneNumberManagerService");
            serviceField.setAccessible(true);
            Object serviceInstance = serviceField.get(null);

            // 3. Assert that the service instance is not null to verify successful initialization.
            assertNotNull("PhoneNumberManagerService should be initialized",
                    serviceInstance);

        } catch (NoSuchFieldException e) {
            fail("Could not find the internal service field. The implementation may have changed. "
                    + e);
        } catch (Exception e) {
            fail("An unexpected exception was thrown during the test: " + e);
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.CINNAMON_BUN)
    @RequiresFlagsEnabled(Flags.FLAG_USE_ONS_MAINLINE)
    public void testInitializeWithContext_initializesOns() {
        assumeTrue("ONS Mainline requires Cinnamon Bun 2 or higher",
                Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.CINNAMON_BUN_2);
        try {
            TelephonyServicesInitializer.initialize(mContext);

            Field serviceField = TelephonyServicesInitializer.class.getDeclaredField(
                    "sOnsServiceInstance");
            serviceField.setAccessible(true);
            Object serviceInstance = serviceField.get(null);

            assertNotNull("sOnsServiceInstance should be initialized", serviceInstance);
        } catch (NoSuchFieldException e) {
            fail("Could not find the internal service field sOnsServiceInstance. " + e);
        } catch (Exception e) {
            fail("An unexpected exception was thrown: " + e);
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.CINNAMON_BUN)
    @RequiresFlagsEnabled(Flags.FLAG_USE_ONS_MAINLINE)
    public void testServiceWrappers_onsServiceRegistered() {
        assumeTrue("ONS Mainline requires Cinnamon Bun 2 or higher",
                Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.CINNAMON_BUN_2);
        Object onsService = mContext.getSystemService(TELEPHONY_ONS_SERVICE);
        assertNotNull("OpportunisticNetworkManager should be registered", onsService);
        assertTrue("onsService should be an instance of OpportunisticNetworkManager",
                onsService instanceof OpportunisticNetworkManager);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_USE_ONS_MAINLINE)
    public void testInitializeWithContext_onOlderSdk_doesNotInitializeOns() {
        assumeTrue("Only runs on versions prior to Cinnamon Bun 2",
                Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN
                || Build.VERSION.SDK_INT_FULL < Build.VERSION_CODES_FULL.CINNAMON_BUN_2);
        try {
            TelephonyServicesInitializer.initialize(mContext);

            Field serviceField = TelephonyServicesInitializer.class.getDeclaredField(
                    "sOnsServiceInstance");
            serviceField.setAccessible(true);
            Object serviceInstance = serviceField.get(null);

            assertNull("sOnsServiceInstance should be null on older SDKs",
                    serviceInstance);
        } catch (NoSuchFieldException e) {
            // Field doesn't exist, which is fine.
        } catch (Exception e) {
            fail("An unexpected exception was thrown: " + e);
        }
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_USE_ONS_MAINLINE)
    public void testServiceWrappers_onsServiceNotRegisteredOnOlderSdk() {
        assumeTrue("Only runs on versions prior to Cinnamon Bun 2",
                Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN
                || Build.VERSION.SDK_INT_FULL < Build.VERSION_CODES_FULL.CINNAMON_BUN_2);
        Object onsService = mContext.getSystemService(TELEPHONY_ONS_SERVICE);
        assertNull("OpportunisticNetworkManager should NOT be registered on older SDKs",
                onsService);
    }
}
