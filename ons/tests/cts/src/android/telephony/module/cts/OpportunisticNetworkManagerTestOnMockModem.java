/*
 * Copyright (C) 2026 The Android Open Source Project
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

package android.telephony.module.cts;

import static android.telephony.SubscriptionManager.DEFAULT_SUBSCRIPTION_ID;
import static android.telephony.SubscriptionManager.INVALID_SUBSCRIPTION_ID;
import static android.telephony.PreferredDataSubscriptionUpdateException.SET_OPPORTUNISTIC_SUB_INACTIVE_SUBSCRIPTION;
import static android.telephony.mockmodem.MockSimService.MOCK_SIM_PROFILE_ID_TWN_CHT;
import static android.telephony.mockmodem.MockSimService.MOCK_SIM_PROFILE_ID_TWN_FET;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import android.app.AppOpsManager;
import android.content.BroadcastReceiver;
import android.os.Build;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.OutcomeReceiver;
import android.os.ParcelUuid;
import android.os.Process;
import android.os.SystemProperties;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.telephony.AvailableNetworkInfo;
import android.telephony.NetworkRegistrationInfo;
import android.telephony.OpportunisticNetworkManager;
import android.telephony.PreferredDataSubscriptionUpdateException;
import android.telephony.SetPreferredDataSubscriptionRequest;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;
import android.telephony.UpdateAvailableNetworksException;
import android.telephony.OpportunisticNetworkException;
import android.telephony.mockmodem.MockModemManager;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.AppOpsUtils;
import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.CarrierPrivilegeUtils;
import com.android.compatibility.common.util.ShellIdentityUtils;
import com.android.compatibility.common.util.ThrowingRunnable;
import com.android.telephony.flags.Flags;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

@RunWith(AndroidJUnit4.class)
@RequiresFlagsEnabled({
    Flags.FLAG_ENABLE_ONS_MAINLINE_API,
    com.android.internal.telephony.flags.Flags.FLAG_USE_ONS_MAINLINE
})
public class OpportunisticNetworkManagerTestOnMockModem {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule =
            DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final String RESOURCE_PACKAGE_NAME = "android";
    private static final int SUCCESS = 0;
    private static final int TIMEOUT_WAIT_FOR_SIM_STATE_SECONDS = 30;
    private static final int TIMEOUT_WAIT_FOR_SUB_STATE_SECONDS = 30;

    protected static final boolean VDBG = true;
    protected static final String TAG = "OpptMockModemTest";

    protected static MockModemManager sMockModemManager;
    protected static boolean sIsMultiSimDevice;
    private static final int NUM_SLOTS_PROPERTY = SystemProperties.getInt(
        "ro.telephony.sim_slots.count", -1);
    protected static boolean IS_ESIM_ONLY_DEVICE = NUM_SLOTS_PROPERTY == 1;

    protected static final int PRIMARY_SIM_SLOT_INDEX = 0;
    protected static final int OPPT_SIM_SLOT_INDEX = 1;
    protected static final long TIMEOUT_SET_PREFERRED_OPPT_SUB_SECONDS = 30;
    protected static int sPrimarySubId;
    protected static int sOpptSubId;
    protected static ParcelUuid sSubGroupUuid;
    protected HandlerThread mHandlerThread;
    protected Handler mHandler;
    protected static boolean sShouldTearDownSims = false;

    private OpportunisticNetworkManager mOnsManager;

    @BeforeClass
    public static void beforeAllTests() throws Exception {
        if (VDBG) Log.d(TAG, "beforeAllTests");

        if (!beforeAllTestsCheck()) return;

        createMockModemAndConnectToService();

        if (!shouldTestOpportunisticSubscription()) return;

        sShouldTearDownSims = true;
        // Re-setup SIM cards with profiles that do NOT grant permanent carrier privileges to CTS
        removeSimCard(PRIMARY_SIM_SLOT_INDEX);
        removeSimCard(OPPT_SIM_SLOT_INDEX);

        sPrimarySubId = insertSimCard(PRIMARY_SIM_SLOT_INDEX, MOCK_SIM_PROFILE_ID_TWN_CHT);
        sOpptSubId = insertSimCard(OPPT_SIM_SLOT_INDEX, MOCK_SIM_PROFILE_ID_TWN_FET);

        sSubGroupUuid = createSubGroupOf(List.of(sPrimarySubId, sOpptSubId));
        setSubAsOpportunistic(sOpptSubId, true);
    }

    @AfterClass
    public static void afterAllTests() throws Exception {
        if (VDBG) Log.d(TAG, "afterAllTests");

        if (sShouldTearDownSims) {
            runWithShellPermission(() -> {
                if (sSubGroupUuid != null) {
                    removeSubGroup(sSubGroupUuid);
                }
                setSubAsOpportunistic(sOpptSubId, false);
                removeSimCard(OPPT_SIM_SLOT_INDEX);
                removeSimCard(PRIMARY_SIM_SLOT_INDEX);
            });
        }

        // Drop the shell permission adopted in beforeAllTests
        dropShellPermissions();
        afterAllTestsBase();
    }

    @Before
    public void beforeTest() throws Exception {
        if (VDBG) Log.d(TAG, "beforeTest");
        assumeTrue("Device does not have TELEPHONY feature", hasTelephonyFeature());
        assumeTrue("Skip tests on non multi-SIM devices", sIsMultiSimDevice);
        assumeTrue("Skip tests because SIM is not hot-swap capable", isSimHotSwapCapable());
        assumeTrue("Skip test because use_ons_mainline flag is disabled",
                com.android.internal.telephony.flags.Flags.useOnsMainline());
        assumeTrue("ONS Mainline requires Cinnamon Bun 1 or higher",
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN
                && Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.CINNAMON_BUN_1);

        mHandlerThread = new HandlerThread("PreferredOpptSubTest");
        mHandlerThread.start();
        mHandler = new Handler(mHandlerThread.getLooper());

        mOnsManager = getContext().getSystemService(OpportunisticNetworkManager.class);
        assertNotNull(mOnsManager);

        // Reset the opportunistic sub to be the default.
        setPreferredOpptDataSubWithShellPermissions(
                DEFAULT_SUBSCRIPTION_ID, false, SUCCESS);

        // Ensure ONS is enabled for preferred data sub tests
        setOpportunisticNetworkEnabledWithShellPermissions(true);
    }

    @After
    public void afterTest() throws Exception {
        if (mHandlerThread != null) {
            if (mOnsManager != null) {
                setPreferredOpptDataSubWithShellPermissions(
                        DEFAULT_SUBSCRIPTION_ID, false, SUCCESS);
            }
            mHandlerThread.quitSafely();
            mHandlerThread = null;
            mHandler = null;
        }
        if (VDBG) Log.d(TAG, "afterTest");
    }

    @Test
    @ApiTest(apis = {
        "android.telephony.OpportunisticNetworkManager#requestGetPreferredDataSubscriptionId"
    })
    public void testGetPreferredDataSubscription_withoutPermission_shouldThrow() throws Exception {
        // Revoke READ_PHONE_STATE app op to test without permission
        AppOpsUtils.setUidMode(
                Process.myUid(),
                AppOpsManager.OPSTR_READ_PHONE_STATE,
                AppOpsManager.MODE_IGNORED);

        try {
            runWithAdoptedPermissions(
                    () -> {
                        assertThrows(SecurityException.class,
                                () -> requestGetPreferredDataSubscriptionId());
                    },
                    android.Manifest.permission.ACCESS_NETWORK_STATE);
        } finally {
            // Restore READ_PHONE_STATE app op
            AppOpsUtils.setUidMode(
                    Process.myUid(),
                    AppOpsManager.OPSTR_READ_PHONE_STATE,
                    AppOpsManager.MODE_ALLOWED);
        }
    }

    @Test
    @ApiTest(apis = {
        "android.telephony.OpportunisticNetworkManager#requestSetPreferredDataSubscription"
    })
    public void testSetPreferredDataSubscription_withoutPermission_shouldThrow() throws Exception {
        runWithAdoptedPermissions(
                () -> {
                    SetPreferredDataSubscriptionRequest request =
                            new SetPreferredDataSubscriptionRequest.Builder(DEFAULT_SUBSCRIPTION_ID)
                                    .build();
                    assertThrows(SecurityException.class,
                            () -> requestSetPreferredDataSubscription(request));
                },
                android.Manifest.permission.ACCESS_NETWORK_STATE);
    }

    @Test
    @ApiTest(apis = {
        "android.telephony.OpportunisticNetworkManager#requestSetOpportunisticNetworkEnabled"
    })
    public void testSetOpportunisticNetworkEnabled_withoutPermission_shouldThrow()
            throws Exception {
        runWithAdoptedPermissions(
                () -> {
                    assertThrows(SecurityException.class,
                            () -> requestSetOpportunisticNetworkEnabled(true));
                },
                android.Manifest.permission.ACCESS_NETWORK_STATE);
    }

    @Test
    @ApiTest(apis = {
        "android.telephony.OpportunisticNetworkManager#requestIsOpportunisticNetworkEnabled"
    })
    public void testIsOpportunisticNetworkEnabled_withoutPermission_shouldThrow() throws Exception {
        runWithAdoptedPermissions(
                () -> {
                    assertThrows(SecurityException.class,
                            () -> requestIsOpportunisticNetworkEnabled());
                },
                android.Manifest.permission.ACCESS_NETWORK_STATE);
    }

    @Test
    @ApiTest(apis = {
        "android.telephony.OpportunisticNetworkManager#requestUpdateAvailableNetworks"
    })
    public void testUpdateAvailableNetworks_withoutPermission_shouldThrow() throws Exception {
        runWithAdoptedPermissions(
                () -> {
                    assertThrows(SecurityException.class,
                            () -> requestUpdateAvailableNetworks(new ArrayList<>()));
                },
                android.Manifest.permission.ACCESS_NETWORK_STATE);
    }

    @Test
    @ApiTest(apis = {
        "android.telephony.OpportunisticNetworkManager#requestGetPreferredDataSubscriptionId"
    })
    public void testGetPreferredOpptSub_asSystemApp_isPrimarySubByDefault() throws Exception {
        int preferredSubId = getPreferredOpptDataSubWithShellPermissions();
        assertThat(preferredSubId).isEqualTo(DEFAULT_SUBSCRIPTION_ID);
    }


    @Test
    @ApiTest(apis = {
        "android.telephony.OpportunisticNetworkManager#requestSetPreferredDataSubscription",
        "android.telephony.OpportunisticNetworkManager#requestGetPreferredDataSubscriptionId"
    })
    public void testSetPreferredOpptSub_asSystemApp_toOutOfServiceOpptSub_withoutValidation()
            throws Exception {
        enableOpptSubNetworkService(false);
        setPreferredOpptDataSubWithShellPermissions(
                sOpptSubId, false, SUCCESS);
        int preferredSubId = getPreferredOpptDataSubWithShellPermissions();
        assertThat(preferredSubId).isEqualTo(sOpptSubId);
    }

    @Test
    @ApiTest(apis = {
        "android.telephony.OpportunisticNetworkManager#requestSetPreferredDataSubscription",
        "android.telephony.OpportunisticNetworkManager#requestGetPreferredDataSubscriptionId"
    })
    public void testSetPreferredOpptSub_asSystemApp_toInServiceOpptSub_withValidation()
            throws Exception {
        enableOpptSubNetworkService(true);
        setPreferredOpptDataSubWithShellPermissions(
                sOpptSubId, true, SUCCESS);
        int preferredSubId = getPreferredOpptDataSubWithShellPermissions();
        assertThat(preferredSubId).isEqualTo(sOpptSubId);
        waitForActiveDataSub(sOpptSubId);
    }

    @Test
    @ApiTest(apis = {
        "android.telephony.OpportunisticNetworkManager#requestSetPreferredDataSubscription",
        "android.telephony.OpportunisticNetworkManager#requestGetPreferredDataSubscriptionId"
    })
    public void testSetPreferredOpptSub_asSystemApp_toInServiceOpptSub_withoutValidation()
            throws Exception {
        enableOpptSubNetworkService(true);
        setPreferredOpptDataSubWithShellPermissions(
                sOpptSubId, false, SUCCESS);
        int preferredSubId = getPreferredOpptDataSubWithShellPermissions();
        assertThat(preferredSubId).isEqualTo(sOpptSubId);
    }

    @Test
    @ApiTest(apis = {
        "android.telephony.OpportunisticNetworkManager#requestSetPreferredDataSubscription",
        "android.telephony.OpportunisticNetworkManager#requestGetPreferredDataSubscriptionId"
    })
    public void testSetPreferredOpptSub_asSystemApp_resetToDefault() throws Exception {
        enableOpptSubNetworkService(true);
        setPreferredOpptDataSubWithShellPermissions(
                sOpptSubId, false, SUCCESS);
        int preferredSubId = getPreferredOpptDataSubWithShellPermissions();
        assertThat(preferredSubId).isEqualTo(sOpptSubId);

        setPreferredOpptDataSubWithShellPermissions(
                DEFAULT_SUBSCRIPTION_ID, false, SUCCESS);
        preferredSubId = getPreferredOpptDataSubWithShellPermissions();
        assertThat(preferredSubId).isEqualTo(DEFAULT_SUBSCRIPTION_ID);
    }


    @Test
    @ApiTest(apis = {
        "android.telephony.OpportunisticNetworkManager#requestSetPreferredDataSubscription",
        "android.telephony.OpportunisticNetworkManager#requestGetPreferredDataSubscriptionId"
    })
    public void testSetPreferredOpptSub_asCarrierApp_toOutOfServiceOpptSub_withoutValidation()
            throws Throwable {
        enableOpptSubNetworkService(false);
        setPreferredOpptDataSubWithCarrierPrivileges(
                sOpptSubId, false, SUCCESS);
        int preferredSubId = getPreferredOpptDataSubWithCarrierPrivileges();
        assertThat(preferredSubId).isEqualTo(sOpptSubId);
    }

    @Test
    @ApiTest(apis = {
        "android.telephony.OpportunisticNetworkManager#requestSetPreferredDataSubscription",
        "android.telephony.OpportunisticNetworkManager#requestGetPreferredDataSubscriptionId"
    })
    public void testSetPreferredOpptSub_asCarrierApp_toInServiceOpptSub_withValidation()
            throws Throwable {
        enableOpptSubNetworkService(true);
        setPreferredOpptDataSubWithCarrierPrivileges(
                sOpptSubId, true, SUCCESS);
        int preferredSubId = getPreferredOpptDataSubWithCarrierPrivileges();
        assertThat(preferredSubId).isEqualTo(sOpptSubId);
        waitForActiveDataSub(sOpptSubId);
    }

    @Test
    @ApiTest(apis = {
        "android.telephony.OpportunisticNetworkManager#requestSetPreferredDataSubscription",
        "android.telephony.OpportunisticNetworkManager#requestGetPreferredDataSubscriptionId"
    })
    public void testSetPreferredOpptSub_asCarrierApp_toInServiceOpptSub_withoutValidation()
            throws Throwable {
        enableOpptSubNetworkService(true);
        setPreferredOpptDataSubWithCarrierPrivileges(
                sOpptSubId, false, SUCCESS);
        int preferredSubId = getPreferredOpptDataSubWithCarrierPrivileges();
        assertThat(preferredSubId).isEqualTo(sOpptSubId);
    }

    @Test
    @ApiTest(apis = {
        "android.telephony.OpportunisticNetworkManager#requestSetPreferredDataSubscription",
        "android.telephony.OpportunisticNetworkManager#requestGetPreferredDataSubscriptionId"
    })
    public void testSetPreferredOpptSub_asCarrierApp_resetToDefault() throws Throwable {
        enableOpptSubNetworkService(true);
        setPreferredOpptDataSubWithCarrierPrivileges(
                sOpptSubId, false, SUCCESS);
        int preferredSubId = getPreferredOpptDataSubWithCarrierPrivileges();
        assertThat(preferredSubId).isEqualTo(sOpptSubId);

        setPreferredOpptDataSubWithCarrierPrivileges(
                DEFAULT_SUBSCRIPTION_ID, false, SUCCESS);
        preferredSubId = getPreferredOpptDataSubWithCarrierPrivileges();
        assertThat(preferredSubId).isEqualTo(DEFAULT_SUBSCRIPTION_ID);
    }

    @Test
    @ApiTest(apis = {
        "android.telephony.OpportunisticNetworkManager#requestSetOpportunisticNetworkEnabled",
        "android.telephony.OpportunisticNetworkManager#requestIsOpportunisticNetworkEnabled"
    })
    public void testSetOpportunisticNetworkEnabled() throws Exception {
        boolean isEnabled = isOpportunisticNetworkEnabledWithShellPermissions();
        assertTrue(isEnabled);

        setOpportunisticNetworkEnabledWithShellPermissions(false);
        isEnabled = isOpportunisticNetworkEnabledWithShellPermissions();
        assertThat(isEnabled).isFalse();
    }

    @Test
    @ApiTest(apis = "android.telephony.OpportunisticNetworkManager#requestUpdateAvailableNetworks")
    public void testUpdateAvailableNetworks_success() throws Exception {
        List<String> mccMncs = new ArrayList<>();
        mccMncs.add("46697");
        List<Integer> bands = new ArrayList<>();
        List<AvailableNetworkInfo> availableNetworkInfos = new ArrayList<>();
        AvailableNetworkInfo availableNetworkInfo =
                new AvailableNetworkInfo(
                        sOpptSubId, AvailableNetworkInfo.PRIORITY_HIGH, mccMncs, bands);
        availableNetworkInfos.add(availableNetworkInfo);

        // Update with available network info
        updateAvailableNetworksWithShellPermissionsOns(
                availableNetworkInfos, SUCCESS);

        // Clear all the operations at the end of test.
        availableNetworkInfos.clear();
        updateAvailableNetworksWithShellPermissionsOns(
                availableNetworkInfos, SUCCESS);
    }

    @Test
    @ApiTest(apis = "android.telephony.OpportunisticNetworkManager#requestUpdateAvailableNetworks")
    public void testUpdateAvailableNetworks_invalidArguments() throws Exception {
        int invalidSubId = 9999;
        List<String> mccMncs = new ArrayList<>();
        List<Integer> bands = new ArrayList<>();
        List<AvailableNetworkInfo> availableNetworkInfos = new ArrayList<>();

        AvailableNetworkInfo availableNetworkInfo =
                new AvailableNetworkInfo(
                        invalidSubId, AvailableNetworkInfo.PRIORITY_HIGH, mccMncs, bands);
        availableNetworkInfos.add(availableNetworkInfo);

        // Verify it returns NO_OPPORTUNISTIC_SUB_AVAILABLE error code
        updateAvailableNetworksWithShellPermissionsOns(
                availableNetworkInfos,
                UpdateAvailableNetworksException
                        .UPDATE_AVAILABLE_NETWORKS_NO_OPPORTUNISTIC_SUB_AVAILABLE);
    }

    @Test
    @ApiTest(apis = "android.telephony.OpportunisticNetworkManager#requestUpdateAvailableNetworks")
    public void testUpdateAvailableNetworks_whenServiceDisabled_returnsServiceIsDisabled()
            throws Exception {
        // 1. Disable ONS
        setOpportunisticNetworkEnabledWithShellPermissions(false);
        boolean isEnabled = isOpportunisticNetworkEnabledWithShellPermissions();
        assertThat(isEnabled).isFalse();

        try {
            // 2. Try to update available networks
            List<String> mccMncs = new ArrayList<>();
            mccMncs.add("46697");
            List<Integer> bands = new ArrayList<>();
            List<AvailableNetworkInfo> availableNetworkInfos = new ArrayList<>();
            AvailableNetworkInfo availableNetworkInfo =
                    new AvailableNetworkInfo(
                            sOpptSubId, AvailableNetworkInfo.PRIORITY_HIGH, mccMncs, bands);
            availableNetworkInfos.add(availableNetworkInfo);

            // 3. Verify it returns SERVICE_IS_DISABLED
            updateAvailableNetworksWithShellPermissionsOns(
                    availableNetworkInfos,
                    UpdateAvailableNetworksException.UPDATE_AVAILABLE_NETWORKS_SERVICE_IS_DISABLED);
        } finally {
            // Re-enable ONS at the end of the test to keep test environment clean
            setOpportunisticNetworkEnabledWithShellPermissions(true);
        }
    }

    @Test
    @ApiTest(apis = "android.telephony.OpportunisticNetworkManager#requestUpdateAvailableNetworks")
    public void testUpdateAvailableNetworks_asCarrierApp_success() throws Throwable {
        List<String> mccMncs = new ArrayList<>();
        mccMncs.add("46697");
        List<Integer> bands = new ArrayList<>();
        List<AvailableNetworkInfo> availableNetworkInfos = new ArrayList<>();
        AvailableNetworkInfo availableNetworkInfo =
                new AvailableNetworkInfo(
                        sOpptSubId, AvailableNetworkInfo.PRIORITY_HIGH, mccMncs, bands);
        availableNetworkInfos.add(availableNetworkInfo);

        CarrierPrivilegeUtils.withCarrierPrivileges(
                getContext(),
                List.of(sPrimarySubId, sOpptSubId),
                () -> {
                    try {
                        Future<Void> future = requestUpdateAvailableNetworks(availableNetworkInfos);
                        future.get(TIMEOUT_SET_PREFERRED_OPPT_SUB_SECONDS, TimeUnit.SECONDS);
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });

        // Clear available networks after test
        availableNetworkInfos.clear();
        CarrierPrivilegeUtils.withCarrierPrivileges(
                getContext(),
                List.of(sPrimarySubId, sOpptSubId),
                () -> {
                    try {
                        Future<Void> future = requestUpdateAvailableNetworks(availableNetworkInfos);
                        future.get(TIMEOUT_SET_PREFERRED_OPPT_SUB_SECONDS, TimeUnit.SECONDS);
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
    }

    /* Helper Methods */

    private Future<Integer> requestGetPreferredDataSubscriptionId() {
        CompletableFuture<Integer> future = new CompletableFuture<>();
        mOnsManager.requestGetPreferredDataSubscriptionId(
                Runnable::run,
                new OutcomeReceiver<Integer, OpportunisticNetworkException>() {
                    @Override
                    public void onResult(Integer result) {
                        future.complete(result);
                    }

                    @Override
                    public void onError(OpportunisticNetworkException e) {
                        future.completeExceptionally(e);
                    }
                });
        return future;
    }

    private Future<Void> requestSetPreferredDataSubscription(
            SetPreferredDataSubscriptionRequest request) {
        CompletableFuture<Void> future = new CompletableFuture<>();
        mOnsManager.requestSetPreferredDataSubscription(
                request,
                Runnable::run,
                new OutcomeReceiver<Void, PreferredDataSubscriptionUpdateException>() {
                    @Override
                    public void onResult(Void result) {
                        future.complete(null);
                    }

                    @Override
                    public void onError(PreferredDataSubscriptionUpdateException e) {
                        future.completeExceptionally(e);
                    }
                });
        return future;
    }

    private Future<Void> requestSetOpportunisticNetworkEnabled(boolean enabled) {
        CompletableFuture<Void> future = new CompletableFuture<>();
        mOnsManager.requestSetOpportunisticNetworkEnabled(
                enabled,
                Runnable::run,
                new OutcomeReceiver<Void, OpportunisticNetworkException>() {
                    @Override
                    public void onResult(Void result) {
                        future.complete(null);
                    }

                    @Override
                    public void onError(OpportunisticNetworkException e) {
                        future.completeExceptionally(e);
                    }
                });
        return future;
    }

    private Future<Boolean> requestIsOpportunisticNetworkEnabled() {
        CompletableFuture<Boolean> future = new CompletableFuture<>();
        mOnsManager.requestIsOpportunisticNetworkEnabled(
                Runnable::run,
                new OutcomeReceiver<Boolean, OpportunisticNetworkException>() {
                    @Override
                    public void onResult(Boolean result) {
                        future.complete(result);
                    }

                    @Override
                    public void onError(OpportunisticNetworkException e) {
                        future.completeExceptionally(e);
                    }
                });
        return future;
    }

    private Future<Void> requestUpdateAvailableNetworks(
            List<AvailableNetworkInfo> availableNetworks) {
        CompletableFuture<Void> future = new CompletableFuture<>();
        mOnsManager.requestUpdateAvailableNetworks(
                availableNetworks,
                Runnable::run,
                new OutcomeReceiver<Void, UpdateAvailableNetworksException>() {
                    @Override
                    public void onResult(Void result) {
                        future.complete(null);
                    }

                    @Override
                    public void onError(UpdateAvailableNetworksException e) {
                        future.completeExceptionally(e);
                    }
                });
        return future;
    }

    private void setOpportunisticNetworkEnabledWithShellPermissions(boolean enabled)
            throws Exception {
        runWithAdoptedPermissions(
                () -> {
                    try {
                        requestSetOpportunisticNetworkEnabled(enabled).get(5, TimeUnit.SECONDS);
                    } catch (ExecutionException e) {
                        if (e.getCause() instanceof Exception) {
                            throw (Exception) e.getCause();
                        }
                        throw new Exception(e.getCause());
                    }
                },
                android.Manifest.permission.MODIFY_PHONE_STATE);
    }

    private boolean isOpportunisticNetworkEnabledWithShellPermissions() throws Exception {
        adoptShellPermissions();
        try {
            return requestIsOpportunisticNetworkEnabled().get(5, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof Exception) {
                throw (Exception) e.getCause();
            }
            throw new Exception(e.getCause());
        } finally {
            adoptShellPermissions();
        }
    }

    private static void runWithAdoptedPermissions(ThrowingRunnable action, String... permissions)
            throws Exception {
        if (permissions == null || permissions.length == 0) {
            adoptShellPermissions();
        } else {
            adoptShellPermissions(permissions);
        }
        try {
            action.run();
        } finally {
            // Restore global shell permissions
            adoptShellPermissions();
        }
    }

    private static void runWithShellPermission(ThrowingRunnable action)
            throws Exception {
        adoptShellPermissions();
        try {
            action.run();
        } finally {
            dropShellPermissions();
        }
    }

    private static void adoptShellPermissions() {
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity();
    }

    private static void adoptShellPermissions(String... permissions) {
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .adoptShellPermissionIdentity(permissions);
    }

    private static void dropShellPermissions() {
        InstrumentationRegistry.getInstrumentation()
                .getUiAutomation()
                .dropShellPermissionIdentity();
    }

    /* Base Class Helpers Merged & Optimized */

    private int getPreferredOpptDataSubInternal() throws Exception {
        try {
            return requestGetPreferredDataSubscriptionId().get(5, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof Exception) {
                throw (Exception) e.getCause();
            }
            throw new Exception(e.getCause());
        }
    }

    protected int getPreferredOpptDataSubWithShellPermissions() throws Exception {
        adoptShellPermissions();
        try {
            return getPreferredOpptDataSubInternal();
        } finally {
            dropShellPermissions();
        }
    }

    protected int getPreferredOpptDataSubWithCarrierPrivileges() throws Exception {
        final int[] preferredOpptSub = new int[] {INVALID_SUBSCRIPTION_ID};
        CarrierPrivilegeUtils.withCarrierPrivileges(
                getContext(),
                List.of(sPrimarySubId, sOpptSubId),
                () -> {
                    try {
                        preferredOpptSub[0] = getPreferredOpptDataSubInternal();
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
        return preferredOpptSub[0];
    }

    protected void enableOpptSubNetworkService(boolean inService) throws Exception {
        assertThat(
                        sMockModemManager.changeNetworkService(
                                OPPT_SIM_SLOT_INDEX,
                                MOCK_SIM_PROFILE_ID_TWN_FET,
                                inService,
                                NetworkRegistrationInfo.DOMAIN_PS,
                                /* regFailCause= */ 0))
                .isTrue();
    }

    private void setPreferredOpptDataSubInternal(
            int subId, boolean needsValidation, int expectedResult) throws Exception {
        SetPreferredDataSubscriptionRequest request =
                new SetPreferredDataSubscriptionRequest.Builder(subId)
                        .setValidationNeeded(needsValidation)
                        .build();

        Future<Void> future = requestSetPreferredDataSubscription(request);
        try {
            future.get(TIMEOUT_SET_PREFERRED_OPPT_SUB_SECONDS, TimeUnit.SECONDS);
            int actualResult = SUCCESS;
            assertThat(actualResult).isEqualTo(expectedResult);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof PreferredDataSubscriptionUpdateException) {
                int errorCode = ((PreferredDataSubscriptionUpdateException) cause).getErrorCode();
                assertThat(errorCode).isEqualTo(expectedResult);
            } else if (cause instanceof Exception) {
                throw (Exception) cause;
            } else {
                throw new Exception(cause);
            }
        }
    }

    protected void setPreferredOpptDataSubWithShellPermissions(
            int subId, boolean needsValidation, int expectedResult) throws Exception {
        adoptShellPermissions();
        try {
            setPreferredOpptDataSubInternal(subId, needsValidation, expectedResult);
        } finally {
            dropShellPermissions();
        }
    }

    protected void setPreferredOpptDataSubWithCarrierPrivileges(
            int subId, boolean needsValidation, int expectedResult) throws Throwable {
        CarrierPrivilegeUtils.withCarrierPrivileges(
                getContext(),
                List.of(sPrimarySubId, sOpptSubId),
                () -> {
                    try {
                        setPreferredOpptDataSubInternal(subId, needsValidation, expectedResult);
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
    }

    protected static boolean beforeAllTestsCheck() throws Exception {
        if (VDBG) Log.d(TAG, "beforeAllTestsCheck()");

        if (!hasTelephonyFeature()) {
            Log.d(TAG, "Skipping test that requires FEATURE_TELEPHONY");
            return false;
        }
        MockModemManager.enforceMockModemDeveloperSetting();
        TelephonyManager telephonyManager = getTelephonyManager();
        sIsMultiSimDevice = isMultiSim(telephonyManager);
        Log.d(TAG, "getPhoneCount = " + telephonyManager.getPhoneCount()
                + ", getSupportedModemCount = " + telephonyManager.getSupportedModemCount()
                + ", isMultiSim = " + sIsMultiSimDevice);

        return true;
    }

    protected static void createMockModemAndConnectToService() throws Exception {
        sMockModemManager = new MockModemManager();
        assertNotNull("MockModemManager should not be null", sMockModemManager);
        assertTrue(
                "Failed to connect to MockModemService",
                sMockModemManager.connectMockModemService());
    }

    protected static boolean afterAllTestsBase() throws Exception {
        if (VDBG) Log.d(TAG, "afterAllTestsBase()");

        if (!hasTelephonyFeature() || getTelephonyManager() == null) {
            return false;
        }

        // Rebind all interfaces which is binding to MockModemService to default.
        assertNotNull("MockModemManager should not be null", sMockModemManager);
        assertTrue(
                "Failed to disconnect MockModemService",
                sMockModemManager.disconnectMockModemService());
        sMockModemManager = null;

        return true;
    }

    protected static boolean hasTelephonyFeature() {
        final PackageManager pm = getContext().getPackageManager();
        return pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY);
    }

    protected static boolean hasTelephonyFeature(String featureName) {
        final PackageManager pm = getContext().getPackageManager();
        return pm.hasSystemFeature(featureName);
    }

    private static TelephonyManager getTelephonyManager() {
        return getContext().getSystemService(TelephonyManager.class);
    }

    private static SubscriptionManager getSubscriptionManager() {
        return getContext().getSystemService(SubscriptionManager.class);
    }

    protected static Context getContext() {
        return InstrumentationRegistry.getInstrumentation().getContext();
    }

    protected static boolean isMultiSim(TelephonyManager tm) {
        return tm != null && tm.getPhoneCount() > 1;
    }

    protected static boolean isSimHotSwapCapable() {
        boolean isSimHotSwapCapable = false;
        int resourceId =
                getContext()
                        .getResources()
                        .getIdentifier("config_hotswapCapable", "bool", RESOURCE_PACKAGE_NAME);

        if (resourceId > 0) {
            isSimHotSwapCapable = getContext().getResources().getBoolean(resourceId);
        } else {
            Log.d(TAG, "Fail to get the resource Id, using default.");
        }

        Log.d(TAG, "isSimHotSwapCapable = " + (isSimHotSwapCapable ? "true" : "false"));

        return isSimHotSwapCapable;
    }

    public static MockModemManager getMockModemManager() {
        return sMockModemManager;
    }

    protected static void waitForSimCardState(int slotIndex, int expectedState) throws Exception {
        CompletableFuture<Void> future = new CompletableFuture<>();
        BroadcastReceiver receiver =
                new BroadcastReceiver() {
                     @Override
                     public void onReceive(Context context, Intent intent) {
                          if (!TelephonyManager.ACTION_SIM_CARD_STATE_CHANGED.equals(
                                  intent.getAction())) {
                              return;
                          }
                          if (intent.getIntExtra(SubscriptionManager.EXTRA_SLOT_INDEX, -1)
                                  == slotIndex) {
                              int currentState =
                                      intent.getIntExtra(
                                              TelephonyManager.EXTRA_SIM_STATE,
                                              TelephonyManager.SIM_STATE_UNKNOWN);
                              if (currentState == expectedState) {
                                  future.complete(null);
                              }
                          }
                     }
                };
        adoptShellPermissions();
        try {
            TelephonyManager telephonyManager = getTelephonyManager();
            if (telephonyManager.getSimCardState(sMockModemManager.getSimPhysicalSlotId(slotIndex))
                    == expectedState) {
                return;
            }

            IntentFilter filter = new IntentFilter(TelephonyManager.ACTION_SIM_CARD_STATE_CHANGED);
            try {
                getContext().registerReceiver(receiver, filter);

                try {
                    future.get(TIMEOUT_WAIT_FOR_SIM_STATE_SECONDS, TimeUnit.SECONDS);
                } catch (TimeoutException e) {
                    throw new AssertionError(
                            "Timeout waiting for SIM state "
                                     + expectedState
                                     + " on slot "
                                     + slotIndex
                                     + ". Current state is "
                                     + telephonyManager.getSimCardState(slotIndex),
                            e);
                }
            } finally {
                getContext().unregisterReceiver(receiver);
            }
        } finally {
            dropShellPermissions();
        }
    }

    protected static void waitForSimApplicationState(int slotIndex, int expectedState)
            throws Exception {
        CompletableFuture<Void> future = new CompletableFuture<>();
        BroadcastReceiver receiver =
                new BroadcastReceiver() {
                     @Override
                     public void onReceive(Context context, Intent intent) {
                          if (!TelephonyManager.ACTION_SIM_APPLICATION_STATE_CHANGED.equals(
                                  intent.getAction())) {
                               return;
                          }
                          if (intent.getIntExtra(SubscriptionManager.EXTRA_SLOT_INDEX, -1)
                                  == slotIndex) {
                               int currentState =
                                       intent.getIntExtra(
                                               TelephonyManager.EXTRA_SIM_STATE,
                                               TelephonyManager.SIM_STATE_UNKNOWN);
                               if (currentState == expectedState) {
                                   future.complete(null);
                               }
                          }
                     }
                };
        adoptShellPermissions();
        try {
            TelephonyManager telephonyManager = getTelephonyManager();
            int physicalSlotIndex = sMockModemManager.getSimPhysicalSlotId(slotIndex);
            if (telephonyManager.getSimApplicationState(physicalSlotIndex) == expectedState) {
                return;
            }

            IntentFilter filter =
                    new IntentFilter(TelephonyManager.ACTION_SIM_APPLICATION_STATE_CHANGED);
            try {
                getContext().registerReceiver(receiver, filter);

                if (telephonyManager.getSimApplicationState(physicalSlotIndex) == expectedState) {
                    return;
                }

                try {
                    future.get(TIMEOUT_WAIT_FOR_SIM_STATE_SECONDS, TimeUnit.SECONDS);
                } catch (TimeoutException e) {
                    throw new AssertionError(
                            "Timeout waiting for SIM application state "
                                     + expectedState
                                     + " on slot "
                                     + slotIndex
                                     + ". Current state is "
                                     + telephonyManager.getSimApplicationState(physicalSlotIndex),
                            e);
                }
            } finally {
                getContext().unregisterReceiver(receiver);
            }
        } finally {
            dropShellPermissions();
        }
    }

    protected static int getActiveSubId(int phoneId) {
        SubscriptionManager subscriptionManager = getSubscriptionManager();
        int[] allSubs =
                ShellIdentityUtils.invokeMethodWithShellPermissions(
                        subscriptionManager, (sm) -> sm.getActiveSubscriptionIdList());
        int sub = SubscriptionManager.getSubscriptionId(phoneId);
        return Arrays.stream(allSubs).anyMatch(e -> e == sub)
                ? sub
                : SubscriptionManager.INVALID_SUBSCRIPTION_ID;
    }

    protected static void waitForActiveDataSub(int expectedSubId) throws Exception {
        CompletableFuture<Void> future = new CompletableFuture<>();
        ActiveDataSubscriptionIdListener callback =
                new ActiveDataSubscriptionIdListener(expectedSubId, future);
        TelephonyManager telephonyManager = getTelephonyManager();
        telephonyManager.registerTelephonyCallback(getContext().getMainExecutor(), callback);
        try {
            future.get(TIMEOUT_WAIT_FOR_SUB_STATE_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            throw new AssertionError("Timeout waiting for active data sub " + expectedSubId, e);
        } finally {
            telephonyManager.unregisterTelephonyCallback(callback);
        }
    }

    protected static void waitForSubscriptionCondition(String message, Supplier<Boolean> condition)
            throws Exception {
        if (condition.get()) {
            return;
        }

        CompletableFuture<Void> future = new CompletableFuture<>();
        SubscriptionManager.OnSubscriptionsChangedListener listener =
                new SubscriptionManager.OnSubscriptionsChangedListener() {
                      @Override
                      public void onSubscriptionsChanged() {
                          if (condition.get()) {
                               future.complete(null);
                          }
                      }
                 };

        SubscriptionManager subscriptionManager = getSubscriptionManager();
        subscriptionManager.addOnSubscriptionsChangedListener(
                getContext().getMainExecutor(), listener);

        try {
            future.get(TIMEOUT_WAIT_FOR_SUB_STATE_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            throw new AssertionError("Timeout waiting for " + message, e);
        } finally {
            subscriptionManager.removeOnSubscriptionsChangedListener(listener);
        }
    }

    protected static int waitForValidSubscriptionId(int slotIndex) throws Exception {
        final int[] subId = new int[] {INVALID_SUBSCRIPTION_ID};
        waitForSubscriptionCondition(
                "valid subscription ID on slot " + slotIndex,
                () -> {
                    SubscriptionInfo subInfo =
                            getSubscriptionManager().getActiveSubscriptionInfoForSimSlotIndex(
                                     slotIndex);
                    if (subInfo != null) {
                        subId[0] = subInfo.getSubscriptionId();
                        return true;
                    }
                    return false;
                });
        return subId[0];
    }

    protected static int insertSimCard(int simSlotIndex, int simProfileId) throws Exception {
        adoptShellPermissions();
        try {
            assertThat(sMockModemManager.insertSimCard(simSlotIndex, simProfileId)).isTrue();
            waitForSimCardState(simSlotIndex, TelephonyManager.SIM_STATE_PRESENT);
            int subId = waitForValidSubscriptionId(simSlotIndex);
            waitForSimApplicationState(simSlotIndex, TelephonyManager.SIM_STATE_LOADED);
            return subId;
        } finally {
            dropShellPermissions();
        }
    }

    protected static void removeSimCard(int simSlotIndex) throws Exception {
        runWithShellPermission(() -> {
            if (!sMockModemManager.isSimCardPresent(simSlotIndex)) {
                return;
            }
            assertThat(sMockModemManager.removeSimCard(simSlotIndex)).isTrue();
        });
    }

    protected static void setSubAsOpportunistic(int subId, boolean opportunistic) throws Exception {
        runWithShellPermission(() -> {
            getSubscriptionManager().setOpportunistic(opportunistic, subId);
        });
    }

    protected static ParcelUuid createSubGroupOf(List<Integer> subIds) throws Exception {
        adoptShellPermissions();
        try {
            return getSubscriptionManager().createSubscriptionGroup(subIds);
        } finally {
            dropShellPermissions();
        }
    }

    protected static void removeSubGroup(ParcelUuid subGroupUuid) throws Exception {
        runWithShellPermission(() -> {
            SubscriptionManager subscriptionManager = getSubscriptionManager();
            subscriptionManager.removeSubscriptionsFromGroup(
                    subscriptionManager.getSubscriptionsInGroup(subGroupUuid).stream()
                            .map(SubscriptionInfo::getSubscriptionId)
                            .toList(),
                    subGroupUuid);
        });
    }

    protected static class ActiveDataSubscriptionIdListener extends TelephonyCallback
            implements TelephonyCallback.ActiveDataSubscriptionIdListener {
        private final int mExpectedSubId;
        private final CompletableFuture<Void> mFuture;

        ActiveDataSubscriptionIdListener(int expectedSubId, CompletableFuture<Void> future) {
            this.mExpectedSubId = expectedSubId;
            this.mFuture = future;
        }

        @Override
        public void onActiveDataSubscriptionIdChanged(int subId) {
            if (mExpectedSubId == subId) {
                mFuture.complete(null);
            }
        }
    }

    protected static boolean shouldTestOpportunisticSubscription() {
        return (sIsMultiSimDevice && isSimHotSwapCapable());
    }


    private void updateAvailableNetworksWithShellPermissionsOns(
            List<AvailableNetworkInfo> availableNetworks, int expectedResult) throws Exception {
        adoptShellPermissions();
        try {
            Future<Void> future = requestUpdateAvailableNetworks(availableNetworks);
            try {
                future.get(TIMEOUT_SET_PREFERRED_OPPT_SUB_SECONDS, TimeUnit.SECONDS);
                int actualResult = SUCCESS;
                assertThat(actualResult).isEqualTo(expectedResult);
            } catch (ExecutionException e) {
                Throwable cause = e.getCause();
                if (cause instanceof UpdateAvailableNetworksException) {
                    int errorCode = ((UpdateAvailableNetworksException) cause).getErrorCode();
                    assertThat(errorCode).isEqualTo(expectedResult);
                } else if (cause instanceof Exception) {
                    throw (Exception) cause;
                } else {
                    throw new Exception(cause);
                }
            }
        } finally {
            dropShellPermissions();
        }
    }
}
