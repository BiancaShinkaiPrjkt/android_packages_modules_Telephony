/*
 * Copyright (C) 2018 The Android Open Source Project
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

package com.android.internal.telephony.ons;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.annotation.Hide;
import android.annotation.PermissionManuallyEnforced;
import android.annotation.SuppressLint;
import android.app.ActivityManager;
import android.app.AppOpsManager;
import android.compat.Compatibility;
import android.compat.annotation.ChangeId;
import android.compat.annotation.EnabledAfter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Process;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.RemoteException;
import android.os.SystemProperties;
import android.os.TelephonyServiceManager.ServiceRegisterer;
import android.os.UserHandle;
import android.os.UserManager;
import android.telephony.AvailableNetworkInfo;
import android.telephony.CarrierConfigManager;
import android.telephony.PreferredDataSubscriptionUpdateException;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyFrameworkInitializer;
import android.telephony.TelephonyManager;
import android.telephony.UpdateAvailableNetworksException;
import android.util.Log;

import com.android.internal.annotations.GuardedBy;
import com.android.internal.annotations.VisibleForTesting;
import com.android.internal.telephony.flags.Flags;

import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CountDownLatch;

/**
 * OpportunisticNetworkService implements ions.
 * It scans network and matches the results with opportunistic subscriptions.
 * Use the same to provide user opportunistic data in areas with corresponding networks
 *
 * Thread safety: The OpportunisticNetworkService (ONS) instantiates a single worker HandlerThread
 * on initialization. This thread is used by all handlers in the ONS, which allows most ONS state to
 * be thread-safe by default. To keep this true, adhere to the following policies:
 *
 * - Do not create new threads - use the ONS worker thread to create new handlers
 * - Do not lock longer than is necessary to update state
 * - If possible, isolate read/mutation of proteced state to helpers to ensure locking is short
 * - Post work for external calls to a handler as soon as preconditions are checked
 * - External calls that cannot be posted to a handler must ensure they are locking any accessed
 *   state
 */
@Hide
public class OpportunisticNetworkService {
    @VisibleForTesting Context mContext;
    private TelephonyManager mTelephonyManager;
    @VisibleForTesting PackageManager mPackageManager;
    @VisibleForTesting SubscriptionManager mSubscriptionManager;
    @VisibleForTesting Handler mHandler = null;

    private final Object mLock = new Object();
    @GuardedBy("mLock")
    @VisibleForTesting boolean mIsEnabled;
    @VisibleForTesting ONSProfileSelector mProfileSelector;
    @GuardedBy("mLock")
    private SharedPreferences mSharedPref;
    @GuardedBy("mLock")
    @VisibleForTesting HashMap<String, ONSConfigInput> mONSConfigInputHashMap;
    private int mVendorApiLevel;

    private static final String TAG = "ONS";
    private static final String PREF_NAME = TAG;
    private static final String PREF_ENABLED = "isEnabled";
    private static final String CARRIER_APP_CONFIG_NAME = "carrierApp";
    private static final String SYSTEM_APP_CONFIG_NAME = "systemApp";
    private static final boolean DBG = true;
    /** Message to indicate sim state update */
    private static final int MSG_SIM_STATE_CHANGE = 1;
    @VisibleForTesting CarrierConfigManager mCarrierConfigManager;
    @VisibleForTesting protected UserManager mUserManager;

    /**
     * To expand the error codes for {@link TelephonyManager#updateAvailableNetworks} and
     * {@link TelephonyManager#setPreferredOpportunisticDataSubscription}.
     */
    @ChangeId
    @EnabledAfter(targetSdkVersion = Build.VERSION_CODES.Q)
    static final long CALLBACK_ON_MORE_ERROR_CODE_CHANGE = 130595455L;

    /**
     * Profile selection callback. Will be called once Profile selector decides on
     * the opportunistic data profile.
     */
    private ONSProfileSelector.ONSProfileSelectionCallback  mProfileSelectionCallback =
            new ONSProfileSelector.ONSProfileSelectionCallback() {

                @Override
                public void onProfileSelectionDone() {
                    logDebug("profile selection done");
                }
            };

    /** Broadcast receiver to get SIM card state changed event */
    private final BroadcastReceiver mBroadcastReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (TelephonyManager.ACTION_SIM_CARD_STATE_CHANGED.equals(action)) {
                mHandler.sendEmptyMessage(MSG_SIM_STATE_CHANGE);
            } else if (ONSProfileSelector.ACTION_SUB_SWITCH.equals(action)) {
                mHandler.post(() -> {
                    if (mProfileSelector != null) {
                        mProfileSelector.onSubSwitchComplete(intent);
                    }
                });
            }
        }
    };

    private void createMsgHandler() {
        mHandler = new Handler(Looper.myLooper()) {
            @Override
            public void handleMessage(Message msg) {
                switch (msg.what) {
                    case MSG_SIM_STATE_CHANGE:
                        handleSimStateChange();
                        break;
                    default:
                        log("invalid message");
                        break;
                }
            }
        };
    }

    private OpportunisticNetworkService() {}

    public static OpportunisticNetworkService initialize(Context context) {
        OpportunisticNetworkService service = new OpportunisticNetworkService();
        service.startWorkerThreadAndInit(context);
        return service;
    }

    public IBinder getBinder() {
        return mBinder;
    }

    private void startWorkerThreadAndInit(Context context) {
        Thread thread;
        CountDownLatch initLatch = Flags.onsHandlerThread() ? new CountDownLatch(1) : null;
        if (Flags.onsHandlerThread()) {
            thread = new HandlerThread(TAG) {
                @Override
                protected void onLooperPrepared() {
                    try {
                        initializeInternal(context);
                    } catch (Throwable t) {
                        log(t.getLocalizedMessage());
                    } finally {
                        // Regardless of success or failure, unblock waiting threads.
                        initLatch.countDown();
                    }
                }
            };
        } else {
            thread = new Thread() {
                @Override
                public void run() {
                    super.run();
                    Looper.prepare();
                    Looper looper = Looper.myLooper();
                    initializeInternal(context);
                    synchronized (this) {
                        this.notifyAll();
                    }
                    looper.loop();
                }
            };
        }

        if (Flags.onsHandlerThread()) {
            thread.start();
            try {
                initLatch.await();
            } catch (InterruptedException e) {
                log(e.getLocalizedMessage());
            }
        } else {
            synchronized (thread) {
                thread.start();
                try {
                    thread.wait();
                } catch (Exception e) {
                    log(e.getLocalizedMessage());
                }
            }
        }
    }

    private static boolean enforceModifyPhoneStatePermission(Context context) {
        return context.checkCallingOrSelfPermission(android.Manifest.permission.MODIFY_PHONE_STATE)
                == PackageManager.PERMISSION_GRANTED;
    }

    @VisibleForTesting
    protected void handleSimStateChange() {
        logDebug("SIM state changed");

        ONSConfigInput carrierAppConfigInput = getCarrierAppConfig();
        if (carrierAppConfigInput == null) {
            return;
        }
        List<SubscriptionInfo> subscriptionInfos =
            mSubscriptionManager.getCompleteActiveSubscriptionInfoList();
        if (subscriptionInfos == null) {
          return;
        }

        logDebug("handleSimStateChange: subscriptionInfos - " + subscriptionInfos);
        for (SubscriptionInfo subscriptionInfo : subscriptionInfos) {
            if (subscriptionInfo.getSubscriptionId() == carrierAppConfigInput.primarySub()) {
                return;
            }
        }

        logDebug("Carrier subscription is not available, removing entry");
        setCarrierAppConfig(null);
        if (!getEnableState()) {
            return;
        }
        ONSConfigInput systemConfig = getSystemAppConfig();
        if (systemConfig != null) {
            mProfileSelector.startProfileSelection(
                    systemConfig.availableNetworkInfos(),
                    systemConfig.availableNetworkCallback());
        }
    }

    private boolean hasOpportunisticSubPrivilege(String callingPackage, int subId) {
        return mTelephonyManager.createForSubscriptionId(subId).hasCarrierPrivileges()
                || canManageSubscription(
                mProfileSelector.getOpportunisticSubInfo(subId), callingPackage);
    }

    private final IOns.Stub mBinder = new IOns.Stub() {
        /**
         * Enable or disable Opportunistic Network service.
         *
         * This method should be called to enable or disable
         * OpportunisticNetwork service on the device.
         *
         * <p>
         * Requires Permission:
         *   {@link android.Manifest.permission#MODIFY_PHONE_STATE MODIFY_PHONE_STATE}
         * Or the calling app has carrier privileges. @see #hasCarrierPrivileges
         *
         * @param enable enable(True) or disable(False)
         * @param callingPackage caller's package name
         * @return returns true if successfully set.
         */
        @Override
        @PermissionManuallyEnforced
        public boolean setEnable(boolean enable, String callingPackage) {
            enforceCallingOrSelfModifyPermissionOrCarrierPrivilege(
                    SubscriptionManager.getDefaultSubscriptionId(), "setEnable");

            enforceTelephonyFeatureWithException(callingPackage,
                    PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS, "setEnable");

            log("setEnable: " + enable);

            final long identity = Binder.clearCallingIdentity();
            try {
                enableOpportunisticNetwork(enable);
            } finally {
                Binder.restoreCallingIdentity(identity);
            }

            return true;
        }

        /**
         * Is Opportunistic Network service enabled
         *
         * This method should be called to determine if the Opportunistic Network service
         * is enabled
         *
         * <p>
         * Requires Permission:
         *   {@link android.Manifest.permission#READ_PRIVILEGED_PHONE_STATE}
         * Or the calling app has carrier privileges. @see #hasCarrierPrivileges
         *
         * @param callingPackage caller's package name
         */
        @Override
        @PermissionManuallyEnforced
        public boolean isEnabled(String callingPackage) {
            enforceCallingOrSelfReadPrivilegedPhoneStatePermissionOrCarrierPrivilege(
                    SubscriptionManager.getDefaultSubscriptionId(), "isEnabled");

            enforceTelephonyFeatureWithException(callingPackage,
                    PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS, "isEnabled");

            return getEnableState();
        }

        /**
         * Set preferred opportunistic data.
         *
         * <p>Requires that the calling app has carrier privileges on both primary and
         * secondary subscriptions (see
         * {@link TelephonyManager#hasCarrierPrivileges}), or has permission
         * {@link android.Manifest.permission#MODIFY_PHONE_STATE MODIFY_PHONE_STATE}.
         * @param subId which opportunistic subscription
         * {@link SubscriptionManager#getOpportunisticSubscriptions} is preferred for cellular data.
         * Pass {@link SubscriptionManager#DEFAULT_SUBSCRIPTION_ID} to unset the preference
         * @param needValidation whether validation is needed before switch happens.
         * @param callback callback upon request completion.
         * @param callingPackage caller's package name
         *
         */
        @PermissionManuallyEnforced
        public void setPreferredDataSubscriptionId(int subId, boolean needValidation,
                ISetOpportunisticDataCallback callback, String callingPackage) {
            logDebug("setPreferredDataSubscriptionId subId:" + subId
                    + " callingPackage:" + callingPackage);
            if (!enforceModifyPhoneStatePermission(mContext)) {
                enforceCallingOrSelfCarrierPrivilege(
                        SubscriptionManager.getDefaultSubscriptionId(),
                        "setPreferredDataSubscriptionId");
                if (subId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                    enforceCallingOrSelfCarrierPrivilege(subId,
                            "setPreferredDataSubscriptionId");
                }
            } else {
                if (getCarrierAppConfig() != null) {
                    sendSetOpptCallbackHelper(callback,
                            PreferredDataSubscriptionUpdateException
                                    .SET_OPPORTUNISTIC_SUB_VALIDATION_FAILED);
                    return;
                }
            }

            enforceTelephonyFeatureWithException(callingPackage,
                    PackageManager.FEATURE_TELEPHONY_DATA, "setPreferredDataSubscriptionId");

            final long identity = Binder.clearCallingIdentity();
            try {
                mHandler.post(() ->
                    mProfileSelector.selectProfileForData(subId, needValidation, callback));
            } finally {
                Binder.restoreCallingIdentity(identity);
            }
        }

        /**
         * Get preferred default data sub Id
         *
         * <p>Requires that the calling app has carrier privileges
         * (see {@link TelephonyManager#hasCarrierPrivileges}),or has either
         * {@link android.Manifest.permission#READ_PRIVILEGED_PHONE_STATE} or.
         * {@link android.Manifest.permission#READ_PHONE_STATE} permission.
         * @return subId preferred opportunistic subscription id or
         * {@link SubscriptionManager#DEFAULT_SUBSCRIPTION_ID} if there are no preferred
         * subscription id
         *
         */
        @Override
        @PermissionManuallyEnforced
        public int getPreferredDataSubscriptionId(String callingPackage,
                String callingFeatureId) {
            if (!checkReadPhoneStateOnAnyActiveSub(
                    Binder.getCallingPid(),
                    Binder.getCallingUid(),
                    callingPackage,
                    callingFeatureId,
                    "getPreferredDataSubscriptionId")) {
                throw new SecurityException(
                        "getPreferredDataSubscriptionId requires READ_PHONE_STATE,"
                        + " READ_PRIVILEGED_PHONE_STATE, or carrier privileges on"
                        + " any active subscription.");
            }

            enforceTelephonyFeatureWithException(callingPackage,
                    PackageManager.FEATURE_TELEPHONY_DATA, "getPreferredDataSubscriptionId");

            final long identity = Binder.clearCallingIdentity();
            try {
                return mProfileSelector.getPreferredDataSubscriptionId();
            } finally {
                Binder.restoreCallingIdentity(identity);
            }
        }

        /**
         * Update availability of a list of networks in the current location.
         *
         * This api should be called if the caller is aware of the availability of a network
         * at the current location. This information will be used by OpportunisticNetwork service
         * to decide to attach to the network. If an empty list is passed,
         * it is assumed that no network is available.
         *  @param availableNetworks is a list of available network information.
         *  @param callback callback upon request completion.
         *  @param callingPackage caller's package name
         * <p>
         * <p>Requires that the calling app has carrier privileges on both primary and
         * secondary subscriptions (see
         * {@link TelephonyManager#hasCarrierPrivileges}), or has permission
         * {@link android.Manifest.permission#MODIFY_PHONE_STATE MODIFY_PHONE_STATE}.
         *
         */
        @PermissionManuallyEnforced
        public void updateAvailableNetworks(List<AvailableNetworkInfo> availableNetworks,
                IUpdateAvailableNetworksCallback callback, String callingPackage) {
            logDebug("updateAvailableNetworks: " + availableNetworks);
            // check if system app
            if (enforceModifyPhoneStatePermission(mContext)) {

                enforceTelephonyFeatureWithException(callingPackage,
                        PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS, "updateAvailableNetworks");

                final long identity = Binder.clearCallingIdentity();
                try {
                    mHandler.post(() ->
                        handleSystemAppAvailableNetworks(availableNetworks, callback));
                } finally {
                    Binder.restoreCallingIdentity(identity);
                }
            } else {
                // check if the app has primary carrier permission
                enforceCallingOrSelfCarrierPrivilege(
                        SubscriptionManager.getDefaultSubscriptionId(), "updateAvailableNetworks");

                enforceTelephonyFeatureWithException(callingPackage,
                        PackageManager.FEATURE_TELEPHONY_RADIO_ACCESS, "updateAvailableNetworks");

                if (availableNetworks != null && !availableNetworks.isEmpty()) {
                    if (!enforceAvailableNetworksSize(availableNetworks, callback)) {
                        return;
                    }

                    if (!enforceAvailableNetworksContainsOppSub(availableNetworks, callback)) {
                        return;
                    }

                    if (!enforceCarrierPrivilegeOrCanManageSubPermission(
                           availableNetworks, callback, callingPackage)) {
                        return;
                    }
                }

                final long identity = Binder.clearCallingIdentity();
                try {
                    mHandler.post(() ->
                        handleCarrierAppAvailableNetworks(availableNetworks, callback,
                                callingPackage));
                } finally {
                    Binder.restoreCallingIdentity(identity);
                }
            }
        }

        /**
         * Returns true if all size conditions are met, otherwise
         * returns false and invokes the appropriate callback if
         * applicable.
         */
        private boolean enforceAvailableNetworksSize(
                @NonNull List<AvailableNetworkInfo> availableNetworks,
                IUpdateAvailableNetworksCallback callbackStub) {
            /* carrier apps should report only subscription */
            if (availableNetworks.size() != 1) {
                log("Carrier app should not pass more than one subscription");
                if (Compatibility.isChangeEnabled(CALLBACK_ON_MORE_ERROR_CODE_CHANGE)) {
                    sendUpdateNetworksCallbackHelper(callbackStub,
                            UpdateAvailableNetworksException
                                    .UPDATE_AVAILABLE_NETWORKS_MULTIPLE_NETWORKS_NOT_SUPPORTED);
                } else {
                    sendUpdateNetworksCallbackHelper(callbackStub,
                            UpdateAvailableNetworksException
                                    .UPDATE_AVAILABLE_NETWORKS_INVALID_ARGUMENTS);
                }
                return false;
            }
            return true;
        }

        /**
         * Returns true if availableNetworks contains an opportunistic
         * subscription, otherwise returns false and invokes the
         * appropriate callback if applicable.
         */
        private boolean enforceAvailableNetworksContainsOppSub(
                @NonNull List<AvailableNetworkInfo> availableNetworks,
                IUpdateAvailableNetworksCallback callbackStub) {
            if (!mProfileSelector.hasOpportunisticSub(availableNetworks)) {
                log("No opportunistic subscriptions received");
                if (Compatibility.isChangeEnabled(CALLBACK_ON_MORE_ERROR_CODE_CHANGE)) {
                    sendUpdateNetworksCallbackHelper(callbackStub,
                            UpdateAvailableNetworksException
                                    .UPDATE_AVAILABLE_NETWORKS_NO_OPPORTUNISTIC_SUB_AVAILABLE);
                } else {
                    sendUpdateNetworksCallbackHelper(callbackStub,
                            UpdateAvailableNetworksException
                                    .UPDATE_AVAILABLE_NETWORKS_INVALID_ARGUMENTS);
                }
                return false;
            }
            return true;
        }

        /**
         * Returns true if all permissions requirements are met,
         * otherwise returns false and invokes the appropriate
         * callback if applicable.
         */
        private boolean enforceCarrierPrivilegeOrCanManageSubPermission(
                @NonNull List<AvailableNetworkInfo> availableNetworks,
                IUpdateAvailableNetworksCallback callbackStub, String callingPackage) {
            for (AvailableNetworkInfo availableNetworkInfo : availableNetworks) {
                final long identity = Binder.clearCallingIdentity();
                boolean isActiveSubId = false;
                try {
                    isActiveSubId = mSubscriptionManager.isActiveSubscriptionId(
                            availableNetworkInfo.getSubId());
                } finally {
                    Binder.restoreCallingIdentity(identity);
                }
                if (isActiveSubId) {
                    enforceCallingOrSelfCarrierPrivilege(
                        availableNetworkInfo.getSubId(), "updateAvailableNetworks");
                } else {
                    // check if the app has opportunistic carrier permission
                    if (!hasOpportunisticSubPrivilege(callingPackage,
                        availableNetworkInfo.getSubId())) {
                        log("No carrier privilege for opportunistic subscription");
                        sendUpdateNetworksCallbackHelper(callbackStub,
                            TelephonyManager.UPDATE_AVAILABLE_NETWORKS_NO_CARRIER_PRIVILEGE);
                        return false;
                    }
                }
            }
            return true;
        }

        /**
         * Dump the state of {@link IOns}.
         */
        @Override
        @PermissionManuallyEnforced
        public void dump(@NonNull FileDescriptor fd, @NonNull PrintWriter printWriter,
                @NonNull String[] args) {
            OpportunisticNetworkService.this.dump(fd, printWriter, args);
        }
    };

    @VisibleForTesting
    public void destroy() {
        log("Destroyed Successfully...");
        if (mHandler != null && mHandler.getLooper() != null) {
            mHandler.getLooper().quitSafely();
        }
        if (mContext != null && mBroadcastReceiver != null) {
            mContext.unregisterReceiver(mBroadcastReceiver);
        }
        if (mCarrierConfigManager != null && mCarrierConfigChangeListener != null) {
            mCarrierConfigManager.unregisterCarrierConfigChangeListener(
                    mCarrierConfigChangeListener);
        }
    }

    /**
     * Initialize ONS and register as service.
     * Read persistent state to update enable state
     * Start subcomponents if already enabled.
     * @param context context instance
     */
    @VisibleForTesting
    @SuppressLint("NewApi")
    protected void initializeInternal(Context context) {
        mContext = context;
        createMsgHandler();
        mTelephonyManager = mContext.getSystemService(TelephonyManager.class);
        mProfileSelector = new ONSProfileSelector(mContext, mProfileSelectionCallback);
        mSharedPref = mContext.createDeviceProtectedStorageContext().getSharedPreferences(
                PREF_NAME, Context.MODE_PRIVATE);
        mSubscriptionManager = (SubscriptionManager) mContext.getSystemService(
                Context.TELEPHONY_SUBSCRIPTION_SERVICE);
        mONSConfigInputHashMap = new HashMap<String, ONSConfigInput>();

        IntentFilter intentFilter = new IntentFilter();
        intentFilter.addAction(TelephonyManager.ACTION_SIM_CARD_STATE_CHANGED);
        intentFilter.addAction(ONSProfileSelector.ACTION_SUB_SWITCH);
        mContext.registerReceiver(mBroadcastReceiver, intentFilter,
                Context.RECEIVER_NOT_EXPORTED);

        enableOpportunisticNetwork(getPersistentEnableState());
        mCarrierConfigManager = mContext.getSystemService(CarrierConfigManager.class);
        if (mCarrierConfigManager != null) {
            // Registers for carrier config changes and runs on handler thread
            mCarrierConfigManager.registerCarrierConfigChangeListener(mHandler::post,
                    mCarrierConfigChangeListener);
        }
        mUserManager = mContext.getSystemService(UserManager.class);
        mPackageManager = mContext.getPackageManager();
        mVendorApiLevel = SystemProperties.getInt(
                "ro.vendor.api_level", Build.VERSION.DEVICE_INITIAL_SDK_INT);

        // register the service
        if (com.android.telephony.flags.Flags.enableOnsMainlineApi()) {
            ServiceRegisterer opportunisticNetworkServiceRegisterer = TelephonyFrameworkInitializer
                    .getTelephonyServiceManager()
                    .getOpportunisticNetworkServiceRegisterer();
            if (opportunisticNetworkServiceRegisterer.get() == null) {
                opportunisticNetworkServiceRegisterer.publishBinderService(mBinder);
            }
        }
    }

    /**
     * This is only register CarrierConfigChangeListener for testing
     */
    @VisibleForTesting
    protected void registerCarrierConfigChangListener() {
        mCarrierConfigManager.registerCarrierConfigChangeListener(mHandler::post,
                mCarrierConfigChangeListener);
    }

    private final CarrierConfigManager.CarrierConfigChangeListener mCarrierConfigChangeListener =
            new CarrierConfigManager.CarrierConfigChangeListener() {
                @Override
                public void onCarrierConfigChanged(int logicalSlotIndex, int subscriptionId,
                        int carrierId, int specificCarrierId) {

                    boolean isUserUnlocked = mUserManager.isUserUnlocked();
                    if (!isUserUnlocked) {
                        log("User is locked");
                        // Register the UnlockReceiver for trigger after Unlocked.
                        mContext.registerReceiver(mUserUnlockedReceiver, new IntentFilter(
                                        Intent.ACTION_USER_UNLOCKED));
                    }
                }
            };

    /**
     * This is only sent to registered receivers, not manifest receivers.
     * Note: The user's actual state might have changed by the time the broadcast is received.
     */
    private final BroadcastReceiver mUserUnlockedReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_USER_UNLOCKED.equals(intent.getAction())) {
                log("Received UserUnlockedReceiver");
            }
        }
    };

    private void handleCarrierAppAvailableNetworks(
            List<AvailableNetworkInfo> availableNetworks,
            IUpdateAvailableNetworksCallback callbackStub, String callingPackage) {
        boolean isEnabled = getEnableState();
        if (availableNetworks != null && !availableNetworks.isEmpty()) {
            final long identity = Binder.clearCallingIdentity();
            try {
                int defaultVoiceSubId = mSubscriptionManager.getDefaultVoiceSubscriptionId();
                if (defaultVoiceSubId != SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
                    ONSConfigInput onsConfigInput =
                            new ONSConfigInput(
                                    availableNetworks,
                                    callbackStub,
                                    availableNetworks.getFirst().getSubId() /* preferredDataSub */,
                                    defaultVoiceSubId /* primarySub */);
                    setCarrierAppConfig(onsConfigInput);
                }
                // standalone opportunistic subscription should be handled in priority.
                ONSConfigInput systemConfig = getSystemAppConfig();
                if (systemConfig != null) {
                    if (mProfileSelector.containStandaloneOppSubs(
                        systemConfig.availableNetworkInfos())) {
                        log("standalone opportunistic subscription is using.");
                        return;
                    }
                }

                if (isEnabled) {
                    //  if carrier is reporting availability, then it takes higher priority.
                    mProfileSelector.startProfileSelection(availableNetworks, callbackStub);
                } else {
                    if (Compatibility.isChangeEnabled(CALLBACK_ON_MORE_ERROR_CODE_CHANGE)) {
                        sendUpdateNetworksCallbackHelper(callbackStub,
                                TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SERVICE_IS_DISABLED);
                    } else {
                        sendUpdateNetworksCallbackHelper(callbackStub,
                                TelephonyManager.UPDATE_AVAILABLE_NETWORKS_ABORTED);
                    }
                }
            } finally {
                Binder.restoreCallingIdentity(identity);
            }
        } else {
            final long identity = Binder.clearCallingIdentity();
            try {
                setCarrierAppConfig(null);
                if (!isEnabled) {
                    sendUpdateNetworksCallbackHelper(callbackStub,
                        TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SUCCESS);
                    return;
                }
                // If carrier is reporting unavailability, then decide whether to start
                // system app request or not.
                ONSConfigInput systemConfig = getSystemAppConfig();
                if (systemConfig != null) {
                    sendUpdateNetworksCallbackHelper(callbackStub,
                            TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SUCCESS);
                    mProfileSelector.startProfileSelection(
                            systemConfig.availableNetworkInfos(),
                            systemConfig.availableNetworkCallback());
                } else {
                    mProfileSelector.stopProfileSelection(callbackStub);
                }
            } finally {
                Binder.restoreCallingIdentity(identity);
            }
        }
    }

    private void sendUpdateNetworksCallbackHelper(IUpdateAvailableNetworksCallback callback,
            int result) {
        if (callback == null) return;
        try {
            callback.onComplete(result);
        } catch (RemoteException exception) {
            log("RemoteException " + exception);
        }
    }

    private void sendSetOpptCallbackHelper(ISetOpportunisticDataCallback callback, int result) {
        if (callback == null) return;
        try {
            callback.onComplete(result);
        } catch (RemoteException exception) {
            log("RemoteException " + exception);
        }
    }

    private boolean getPersistentEnableState() {
        return mSharedPref.getBoolean(PREF_ENABLED, true);
    }

    private void handleSystemAppAvailableNetworks(
            List<AvailableNetworkInfo> availableNetworks,
            IUpdateAvailableNetworksCallback callbackStub) {
        boolean isEnabled = getEnableState();
        if ((availableNetworks != null) && (!availableNetworks.isEmpty())) {
            // all subscriptions should be opportunistic subscriptions
            if (!mProfileSelector.hasOpportunisticSub(availableNetworks)) {
                log("No opportunistic subscriptions received");
                if (Compatibility.isChangeEnabled(CALLBACK_ON_MORE_ERROR_CODE_CHANGE)) {
                    sendUpdateNetworksCallbackHelper(callbackStub,
                            TelephonyManager
                                    .UPDATE_AVAILABLE_NETWORKS_NO_OPPORTUNISTIC_SUB_AVAILABLE);
                } else {
                    sendUpdateNetworksCallbackHelper(callbackStub,
                            TelephonyManager.UPDATE_AVAILABLE_NETWORKS_INVALID_ARGUMENTS);
                }
                return;
            }
            setSystemAppConfig(new ONSConfigInput(availableNetworks, callbackStub));
            // Reporting availability. proceed if carrier app has not requested any, but
            // standalone opportunistic subscription should be handled in priority.
            ONSConfigInput carrierConfig = getCarrierAppConfig();
            if (isEnabled) {
                if (carrierConfig == null
                        || mProfileSelector.containStandaloneOppSubs(availableNetworks)) {
                    mProfileSelector.startProfileSelection(availableNetworks, callbackStub);
                }
            } else {
                if (Compatibility.isChangeEnabled(CALLBACK_ON_MORE_ERROR_CODE_CHANGE)) {
                    sendUpdateNetworksCallbackHelper(callbackStub,
                            TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SERVICE_IS_DISABLED);
                } else {
                    sendUpdateNetworksCallbackHelper(callbackStub,
                            TelephonyManager.UPDATE_AVAILABLE_NETWORKS_ABORTED);
                }
            }
        } else {
            if (!isEnabled) {
                setSystemAppConfig(null);
                sendUpdateNetworksCallbackHelper(callbackStub,
                    TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SUCCESS);
                return;
            }
            // If system is reporting unavailability, then decide whether to start carrier
            // app request or not.
            setSystemAppConfig(null);
            ONSConfigInput carrierConfig = getCarrierAppConfig();
            if (carrierConfig == null) {
                mProfileSelector.stopProfileSelection(callbackStub);
            } else {
                log("Try to start carrier app request");
                mProfileSelector.startProfileSelection(
                        carrierConfig.availableNetworkInfos(),
                        carrierConfig.availableNetworkCallback());
                sendUpdateNetworksCallbackHelper(callbackStub,
                        TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SUCCESS);
            }
        }
    }

    @Nullable private ONSConfigInput getCarrierAppConfig() {
        return getAppConfig(CARRIER_APP_CONFIG_NAME);
    }

    @Nullable private ONSConfigInput getSystemAppConfig() {
        return getAppConfig(SYSTEM_APP_CONFIG_NAME);
    }

    @Nullable private ONSConfigInput getAppConfig(@NonNull String key) {
        synchronized (mLock) {
            return mONSConfigInputHashMap.get(key);
        }
    }

    private void setCarrierAppConfig(ONSConfigInput config) {
        setAppConfig(CARRIER_APP_CONFIG_NAME, config);
    }

    private void setSystemAppConfig(ONSConfigInput config) {
        setAppConfig(SYSTEM_APP_CONFIG_NAME, config);
    }

    private void setAppConfig(@NonNull String key, ONSConfigInput config) {
        synchronized (mLock) {
            mONSConfigInputHashMap.put(key, config);
        }
    }

    private void updateEnableState(boolean enable) {
        synchronized (mLock) {
            mIsEnabled = enable;
            mSharedPref.edit().putBoolean(PREF_ENABLED, mIsEnabled).apply();
        }
    }

    private boolean getEnableState() {
        synchronized (mLock) {
            return mIsEnabled;
        }
    }

    /**
     * update the enable state
     * start profile selection if enabled.
     * @param enable enable(true) or disable(false)
     */
    private void enableOpportunisticNetwork(boolean enable) {
        if (getEnableState() == enable) {
            return;
        }
        updateEnableState(enable);
        if (!getEnableState()) {
            mProfileSelector.stopProfileSelection(null);
        } else {
            ONSConfigInput carrierConfig = getCarrierAppConfig();
            ONSConfigInput systemConfig = getSystemAppConfig();
            if (carrierConfig != null
                    && carrierConfig.availableNetworkInfos() != null) {
                mProfileSelector.startProfileSelection(
                        carrierConfig.availableNetworkInfos(),
                        carrierConfig.availableNetworkCallback());
            } else if (systemConfig != null
                    && systemConfig.availableNetworkInfos() != null) {
                mProfileSelector.startProfileSelection(
                        systemConfig.availableNetworkInfos(),
                        systemConfig.availableNetworkCallback());
            }
        }
        logDebug("service is enable state " + getEnableState());
    }

    /**
     * Make sure the device has required telephony feature
     *
     * @throws UnsupportedOperationException if the device does not have required telephony feature
     */
    private void enforceTelephonyFeatureWithException(@Nullable String callingPackage,
            @NonNull String telephonyFeature, @NonNull String methodName) {
        if (skipEnforceTelephonyFeatureWithException(callingPackage, mVendorApiLevel)) {
            return;
        }
        if (mPackageManager.hasSystemFeature(telephonyFeature)) {
            return;
        }
        throw new UnsupportedOperationException(
                methodName + " is unsupported without " + telephonyFeature);
    }

    private boolean canManageSubscription(SubscriptionInfo subInfo, String packageName) {
        if (subInfo == null) return false;
        if (UserManager.isHeadlessSystemUserMode()) {
            SubscriptionManager subManager = mContext.createContextAsUser(
                    UserHandle.of(ActivityManager.getCurrentUser()), 0)
                    .getSystemService(SubscriptionManager.class);
            return subManager != null && subManager.canManageSubscription(subInfo, packageName);
        } else {
            return mSubscriptionManager.canManageSubscription(subInfo, packageName);
        }
    }

    private void log(String msg) {
        Log.d(TAG, msg);
    }

    private void logDebug(String msg) {
        if (DBG) Log.d(TAG, msg);
    }

    /**
     * Dump the state of {@link OpportunisticNetworkService}.
     *
     * @param fd File descriptor
     * @param pw Print writer
     * @param args Arguments
     */
    public void dump(@NonNull FileDescriptor fd, @NonNull PrintWriter pw,
            @NonNull String[] args) {
        mContext.enforceCallingOrSelfPermission(android.Manifest.permission.DUMP,
                "Requires android.Manifest.permission.DUMP");
        final long token = Binder.clearCallingIdentity();
        try {
            pw.println(OpportunisticNetworkService.class.getSimpleName() + ":");
            pw.println("  Mainline: true");
            pw.println("  mIsEnabled = " + getEnableState());
            if (mProfileSelector != null) {
                mProfileSelector.dump(fd, pw, args);
            }
        } finally {
            Binder.restoreCallingIdentity(token);
        }
    }

    private static final int TELEPHONY_FEATURE_ENFORCEMENT_VENDOR_API_LEVEL = 202704;
    private static final long ENABLE_FEATURE_MAPPING = 297989574L;

    private int getCarrierPrivilegeStatus(int subId, int uid) {
        if (uid == Process.SYSTEM_UID || uid == Process.PHONE_UID) {
            return TelephonyManager.CARRIER_PRIVILEGE_STATUS_HAS_ACCESS;
        }
        final long identity = Binder.clearCallingIdentity();
        try {
            return mTelephonyManager.createForSubscriptionId(subId).getCarrierPrivilegeStatus(uid);
        } finally {
            Binder.restoreCallingIdentity(identity);
        }
    }

    private boolean checkCarrierPrivilegeForAnySubId(int uid) {
        int[] activeSubIds;
        final long identity = Binder.clearCallingIdentity();
        try {
            activeSubIds = mSubscriptionManager.getCompleteActiveSubscriptionIdList();
        } finally {
            Binder.restoreCallingIdentity(identity);
        }
        for (int activeSubId : activeSubIds) {
            if (getCarrierPrivilegeStatus(activeSubId, uid)
                    == TelephonyManager.CARRIER_PRIVILEGE_STATUS_HAS_ACCESS) {
                return true;
            }
        }
        return false;
    }

    private void enforceCallingOrSelfModifyPermissionOrCarrierPrivilege(int subId, String message) {
        if (mContext.checkCallingOrSelfPermission(android.Manifest.permission.MODIFY_PHONE_STATE)
                == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        enforceCallingOrSelfCarrierPrivilege(subId, message);
    }

    private void enforceCallingOrSelfReadPrivilegedPhoneStatePermissionOrCarrierPrivilege(
            int subId, String message) {
        if (mContext.checkCallingOrSelfPermission(
                android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE)
                == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        enforceCallingOrSelfCarrierPrivilege(subId, message);
    }

    private void enforceCallingOrSelfCarrierPrivilege(int subId, String message) {
        if (getCarrierPrivilegeStatus(subId, Binder.getCallingUid())
                != TelephonyManager.CARRIER_PRIVILEGE_STATUS_HAS_ACCESS) {
            throw new SecurityException(message);
        }
    }

    private boolean checkReadPhoneStateOnAnyActiveSub(
            int pid, int uid, String callingPackage, @Nullable String callingFeatureId,
            String message) {
        if (mContext.checkPermission(
                android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE, pid, uid)
                == PackageManager.PERMISSION_GRANTED) {
            return true;
        }
        if (mContext.checkPermission(android.Manifest.permission.READ_PHONE_STATE, pid, uid)
                != PackageManager.PERMISSION_GRANTED) {
            return checkCarrierPrivilegeForAnySubId(uid);
        }
        AppOpsManager appOps = mContext.getSystemService(AppOpsManager.class);
        return appOps.noteOpNoThrow(AppOpsManager.OPSTR_READ_PHONE_STATE, uid, callingPackage,
                callingFeatureId, null) == AppOpsManager.MODE_ALLOWED;
    }

    private boolean skipEnforceTelephonyFeatureWithException(
            @Nullable String callingPackage, int vendorApiLevel) {
        if (callingPackage == null) {
            return true;
        }
        if (!android.app.compat.CompatChanges.isChangeEnabled(
                ENABLE_FEATURE_MAPPING, callingPackage,
                Binder.getCallingUserHandle())) {
            return true;
        }
        if (vendorApiLevel < TELEPHONY_FEATURE_ENFORCEMENT_VENDOR_API_LEVEL) {
            return true;
        }
        return false;
    }
}
