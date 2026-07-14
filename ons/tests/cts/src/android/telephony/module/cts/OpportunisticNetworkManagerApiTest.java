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

import static com.google.common.truth.Truth.assertThat;

import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.telephony.OpportunisticNetworkException;
import android.telephony.PreferredDataSubscriptionUpdateException;
import android.telephony.SetPreferredDataSubscriptionRequest;
import android.telephony.UpdateAvailableNetworksException;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.compatibility.common.util.ApiTest;
import com.android.telephony.flags.Flags;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
@RequiresFlagsEnabled({
    Flags.FLAG_ENABLE_ONS_MAINLINE_API,
    com.android.internal.telephony.flags.Flags.FLAG_USE_ONS_MAINLINE
})
public class OpportunisticNetworkManagerApiTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule =
            DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    @ApiTest(apis = {
        "android.telephony.SetPreferredDataSubscriptionRequest.Builder#build",
        "android.telephony.SetPreferredDataSubscriptionRequest.Builder#setValidationNeeded",
        "android.telephony.SetPreferredDataSubscriptionRequest#getSubId",
        "android.telephony.SetPreferredDataSubscriptionRequest#isValidationNeeded"
    })
    public void testSetPreferredDataSubscriptionRequestGetters() {
        SetPreferredDataSubscriptionRequest request =
                new SetPreferredDataSubscriptionRequest.Builder(1)
                        .setValidationNeeded(true)
                        .build();

        assertThat(request.getSubId()).isEqualTo(1);
        assertThat(request.isValidationNeeded()).isEqualTo(true);
    }

    @Test
    @ApiTest(apis = {
        "android.telephony.OpportunisticNetworkException#OpportunisticNetworkException",
        "android.telephony.OpportunisticNetworkException#getErrorCode"
    })
    public void testOpportunisticNetworkExceptionMethods() {
        OpportunisticNetworkException exception1 =
                new OpportunisticNetworkException("mock_msg");
        OpportunisticNetworkException exception2 =
                new OpportunisticNetworkException(
                        OpportunisticNetworkException.OPPORTUNISTIC_NETWORK_ERROR_UNKNOWN,
                        "mock_msg");

        assertThat(exception1.getErrorCode()).isEqualTo(
                OpportunisticNetworkException.OPPORTUNISTIC_NETWORK_ERROR_UNKNOWN);
        assertThat(exception2.getErrorCode()).isEqualTo(
                OpportunisticNetworkException.OPPORTUNISTIC_NETWORK_ERROR_UNKNOWN);
    }

    @Test
    @ApiTest(apis = {
        "android.telephony.PreferredDataSubscriptionUpdateException#PreferredDataSubscriptionUpdateException",
        "android.telephony.PreferredDataSubscriptionUpdateException#getErrorCode"
    })
    public void testPreferredDataSubscriptionUpdateExceptionMethods() {
        PreferredDataSubscriptionUpdateException exception =
                new PreferredDataSubscriptionUpdateException(
                        PreferredDataSubscriptionUpdateException.
                                SET_OPPORTUNISTIC_SUB_INACTIVE_SUBSCRIPTION,
                        "mock_msg");

        assertThat(exception.getErrorCode())
                .isEqualTo(PreferredDataSubscriptionUpdateException.
                                SET_OPPORTUNISTIC_SUB_INACTIVE_SUBSCRIPTION);
    }

    @Test
    @ApiTest(apis = {
        "android.telephony.UpdateAvailableNetworksException#UpdateAvailableNetworksException",
        "android.telephony.UpdateAvailableNetworksException#getErrorCode"
    })
    public void testUpdateAvailableNetworksExceptionMethods() {
        UpdateAvailableNetworksException exception =
                new UpdateAvailableNetworksException(
                        UpdateAvailableNetworksException.
                                UPDATE_AVAILABLE_NETWORKS_NO_OPPORTUNISTIC_SUB_AVAILABLE,
                        "mock_msg");

        assertThat(exception.getErrorCode())
                .isEqualTo(UpdateAvailableNetworksException.
                                UPDATE_AVAILABLE_NETWORKS_NO_OPPORTUNISTIC_SUB_AVAILABLE);
    }
}
