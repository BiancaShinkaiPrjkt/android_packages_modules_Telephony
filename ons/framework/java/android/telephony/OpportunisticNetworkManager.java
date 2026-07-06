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

package android.telephony;

import static com.android.telephony.flags.Flags.FLAG_ENABLE_ONS_MAINLINE_API;

import android.annotation.FlaggedApi;
import android.annotation.NonNull;
import android.annotation.RequiresApi;
import android.annotation.RequiresNoPermission;
import android.annotation.RequiresFeature;
import android.annotation.RequiresPermission;
import android.annotation.SystemApi;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.IBinder;
import android.os.OutcomeReceiver;
import android.os.RemoteException;
import android.os.TelephonyServiceManager;
import com.android.internal.telephony.ons.IOns;
import com.android.internal.telephony.ons.ISetOpportunisticDataCallback;
import com.android.internal.telephony.ons.IUpdateAvailableNetworksCallback;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executor;

/**
 * This class provides APIs to manage opportunistic network connections.
 */
@SystemApi(client = SystemApi.Client.MODULE_LIBRARIES)
@FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
@RequiresApi(Build.VERSION_CODES_FULL.CINNAMON_BUN_1)
public class OpportunisticNetworkManager {
    private final Context mContext;

    OpportunisticNetworkManager(@NonNull Context context) {
        mContext = Objects.requireNonNull(context);
    }

    private IOns getIOns() {
        IBinder binder = TelephonyFrameworkInitializer
                .getTelephonyServiceManager()
                .getOpportunisticNetworkServiceRegisterer()
                .get();
        return IOns.Stub.asInterface(binder);
    }

    /**
     * Enable or disable OpportunisticNetworkService.
     *
     * This method should be called to enable or disable
     * OpportunisticNetwork service on the device.
     *
     * @param enabled enable(true) or disable(false)
     * @param executor The executor of where the callback will execute.
     * @param callback Callback will be triggered once it succeeds or fails.
     *                 On success, {@link OutcomeReceiver#onResult} is called with null.
     *                 On failure, {@link OutcomeReceiver#onError} is called with an
     *                 {@link OpportunisticNetworkException}.
     */
    @RequiresPermission(android.Manifest.permission.MODIFY_PHONE_STATE)
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public void requestSetOpportunisticNetworkEnabled(
            boolean enabled,
            @NonNull Executor executor,
            @NonNull OutcomeReceiver<Void, OpportunisticNetworkException> callback) {
        Objects.requireNonNull(executor);
        Objects.requireNonNull(callback);
        IOns iOns = getIOns();
        if (iOns == null) {
            executor.execute(() -> callback.onError(
                    new OpportunisticNetworkException(
                            OpportunisticNetworkException
                                    .OPPORTUNISTIC_NETWORK_ERROR_SERVICE_NOT_AVAILABLE,
                            "ONS service is not available")));
            return;
        }
        try {
            boolean success = iOns.setEnable(enabled, mContext.getOpPackageName());
            executor.execute(() -> {
                if (success) {
                    callback.onResult(null);
                } else {
                    callback.onError(new OpportunisticNetworkException(
                            OpportunisticNetworkException.OPPORTUNISTIC_NETWORK_ERROR_UNKNOWN,
                            "Failed to set enable state"));
                }
            });
        } catch (RemoteException e) {
            executor.execute(() -> callback.onError(new OpportunisticNetworkException(
                    OpportunisticNetworkException
                            .OPPORTUNISTIC_NETWORK_ERROR_REMOTE_SERVICE_EXCEPTION,
                    e.getMessage())));
        }
    }

    /**
     * Check if OpportunisticNetworkService is enabled.
     *
     * This method should be called to determine if the OpportunisticNetworkService is
     * enabled.
     *
     * @param executor The executor of where the callback will execute.
     * @param callback Callback will be triggered once it succeeds or fails.
     *                 On success, {@link OutcomeReceiver#onResult} is called with the
     *                 enabled state.
     *                 On failure, {@link OutcomeReceiver#onError} is called with an
     *                 {@link OpportunisticNetworkException}.
     */
    @RequiresPermission(android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE)
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public void requestIsOpportunisticNetworkEnabled(
            @NonNull Executor executor,
            @NonNull OutcomeReceiver<Boolean, OpportunisticNetworkException> callback) {
        Objects.requireNonNull(executor);
        Objects.requireNonNull(callback);
        IOns iOns = getIOns();
        if (iOns == null) {
            executor.execute(() -> callback.onError(
                    new OpportunisticNetworkException(
                            OpportunisticNetworkException
                                    .OPPORTUNISTIC_NETWORK_ERROR_SERVICE_NOT_AVAILABLE,
                            "ONS service is not available")));
            return;
        }
        try {
            boolean enabled = iOns.isEnabled(mContext.getOpPackageName());
            executor.execute(() -> callback.onResult(enabled));
        } catch (RemoteException e) {
            executor.execute(() -> callback.onError(new OpportunisticNetworkException(
                    OpportunisticNetworkException
                            .OPPORTUNISTIC_NETWORK_ERROR_REMOTE_SERVICE_EXCEPTION,
                    e.getMessage())));
        }
    }

    /**
     * Set preferred opportunistic data subscription.
     *
     * Switch internet data to preferred opportunistic data subscription. This API
     * can result in loss of internet connectivity for a short period of time while internet data
     * is handed over.
     *
     * @param request The request containing the opportunistic subscription details.
     * @param executor The executor of where the callback will execute.
     * @param callback Callback will be triggered once it succeeds or fails.
     *                 On success, {@link OutcomeReceiver#onResult} is called with null.
     *                 On failure, {@link OutcomeReceiver#onError} is called with a
     *                 {@link PreferredDataSubscriptionUpdateException} containing the error code.
     *                 See {@link PreferredDataSubscriptionUpdateException} for more details.
     */
    @RequiresPermission(android.Manifest.permission.MODIFY_PHONE_STATE)
    @RequiresFeature(PackageManager.FEATURE_TELEPHONY_DATA)
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public void requestSetPreferredDataSubscription(
            @NonNull SetPreferredDataSubscriptionRequest request,
            @NonNull Executor executor,
            @NonNull OutcomeReceiver<Void, PreferredDataSubscriptionUpdateException> callback) {
        Objects.requireNonNull(request);
        Objects.requireNonNull(executor);
        Objects.requireNonNull(callback);
        IOns iOns = getIOns();
        if (iOns == null) {
            executor.execute(() -> callback.onError(
                    new PreferredDataSubscriptionUpdateException(
                            PreferredDataSubscriptionUpdateException
                                    .SET_OPPORTUNISTIC_SUB_SERVICE_NOT_AVAILABLE,
                            "ONS service is not available")));
            return;
        }
        try {
            ISetOpportunisticDataCallback callbackStub = new ISetOpportunisticDataCallback.Stub() {
                @Override
                @RequiresNoPermission
                public void onComplete(int result) {
                    executor.execute(() -> {
                        if (result == TelephonyManager.SET_OPPORTUNISTIC_SUB_SUCCESS) {
                            callback.onResult(null);
                        } else {
                            callback.onError(new PreferredDataSubscriptionUpdateException(
                                    result, "Preferred data subscription update failed"));
                        }
                    });
                }
            };
            iOns.setPreferredDataSubscriptionId(request.getSubId(), request.isValidationNeeded(),
                    callbackStub, mContext.getOpPackageName());
        } catch (RemoteException e) {
            executor.execute(() -> callback.onError(new PreferredDataSubscriptionUpdateException(
                    PreferredDataSubscriptionUpdateException
                            .SET_OPPORTUNISTIC_SUB_REMOTE_SERVICE_EXCEPTION,
                    e.getMessage())));
        }
    }

    /**
     * Get preferred opportunistic data subscription ID.
     *
     * @param executor The executor of where the callback will execute.
     * @param callback Callback will be triggered once it succeeds or fails.
     *                 On success, {@link OutcomeReceiver#onResult} is called with the
     *                 preferred opportunistic subscription ID, or
     *                 {@link SubscriptionManager#DEFAULT_SUBSCRIPTION_ID} if there is no preferred
     *                 subscription ID.
     *                 On failure, {@link OutcomeReceiver#onError} is called with an
     *                 {@link OpportunisticNetworkException}.
     */
    @RequiresPermission(anyOf = {
            android.Manifest.permission.READ_PRIVILEGED_PHONE_STATE,
            android.Manifest.permission.READ_PHONE_STATE
    })
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public void requestGetPreferredDataSubscriptionId(
            @NonNull Executor executor,
            @NonNull OutcomeReceiver<Integer, OpportunisticNetworkException> callback) {
        Objects.requireNonNull(executor);
        Objects.requireNonNull(callback);
        IOns iOns = getIOns();
        if (iOns == null) {
            executor.execute(() -> callback.onError(
                    new OpportunisticNetworkException(
                            OpportunisticNetworkException
                                    .OPPORTUNISTIC_NETWORK_ERROR_SERVICE_NOT_AVAILABLE,
                            "ONS service is not available")));
            return;
        }
        try {
            int subId = iOns.getPreferredDataSubscriptionId(
                    mContext.getOpPackageName(), mContext.getAttributionTag());
            executor.execute(() -> callback.onResult(subId));
        } catch (RemoteException e) {
            executor.execute(() -> callback.onError(new OpportunisticNetworkException(
                    OpportunisticNetworkException
                            .OPPORTUNISTIC_NETWORK_ERROR_REMOTE_SERVICE_EXCEPTION,
                    e.getMessage())));
        }
    }

    /**
     * Update availability of a list of networks in the current location.
     *
     * This API should be called to inform OpportunisticNetwork Service about the availability
     * of a network at the current location. This information will be used by OpportunisticNetwork
     * service to enable modem stack and to attach to the network. If an empty list is passed,
     * it is assumed that no network is available and will result in disabling the modem stack
     * to save power. This API does not switch internet data once network attach is completed.
     * Use {@link #requestSetPreferredDataSubscription} to switch internet data after network
     * attach is complete.
     *
     * @param availableNetworks A list of available network information.
     * @param executor The executor of where the callback will execute.
     * @param callback Callback will be triggered once it succeeds or fails.
     *                 On success, {@link OutcomeReceiver#onResult} is called with null.
     *                 On failure, {@link OutcomeReceiver#onError} is called with an
     *                 {@link UpdateAvailableNetworksException} containing the error code.
     *                 See {@link UpdateAvailableNetworksException} for more details.
     */
    @RequiresPermission(android.Manifest.permission.MODIFY_PHONE_STATE)
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public void requestUpdateAvailableNetworks(
            @NonNull List<AvailableNetworkInfo> availableNetworks,
            @NonNull Executor executor,
            @NonNull OutcomeReceiver<Void, UpdateAvailableNetworksException> callback) {
        Objects.requireNonNull(availableNetworks);
        Objects.requireNonNull(executor);
        Objects.requireNonNull(callback);
        IOns iOns = getIOns();
        if (iOns == null) {
            executor.execute(() -> callback.onError(
                    new UpdateAvailableNetworksException(
                            UpdateAvailableNetworksException
                                    .UPDATE_AVAILABLE_NETWORKS_SERVICE_NOT_AVAILABLE,
                            "ONS service is not available")));
            return;
        }
        try {
            IUpdateAvailableNetworksCallback callbackStub =
                    new IUpdateAvailableNetworksCallback.Stub() {
                        @Override
                        @RequiresNoPermission
                        public void onComplete(int result) {
                            executor.execute(() -> {
                                if (result == TelephonyManager.UPDATE_AVAILABLE_NETWORKS_SUCCESS) {
                                    callback.onResult(null);
                                } else {
                                    callback.onError(new UpdateAvailableNetworksException(
                                            result, "Update available networks failed"));
                                }
                            });
                        }
                    };
            iOns.updateAvailableNetworks(availableNetworks, callbackStub,
                    mContext.getOpPackageName());
        } catch (RemoteException e) {
            executor.execute(() -> callback.onError(new UpdateAvailableNetworksException(
                    UpdateAvailableNetworksException
                            .UPDATE_AVAILABLE_NETWORKS_REMOTE_SERVICE_EXCEPTION,
                    e.getMessage())));
        }
    }
}
