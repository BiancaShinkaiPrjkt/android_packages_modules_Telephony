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
import android.annotation.SystemApi;

/**
 * A request parameter object used to set the preferred data subscription.
 *
 * @see OpportunisticNetworkManager#requestSetPreferredDataSubscription
 */
@SystemApi(client = SystemApi.Client.MODULE_LIBRARIES)
@FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
public final class SetPreferredDataSubscriptionRequest {
    private final int mSubId;
    private final boolean mIsValidationNeeded;

    private SetPreferredDataSubscriptionRequest(int subId, boolean isValidationNeeded) {
        mSubId = subId;
        mIsValidationNeeded = isValidationNeeded;
    }

    /**
     * Get the subscription ID.
     *
     * @return The subscription ID.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public int getSubId() {
        return mSubId;
    }

    /**
     * Get whether validation is needed before switching cellular data.
     *
     * @return {@code true} if validation is needed, {@code false} otherwise.
     */
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public boolean isValidationNeeded() {
        return mIsValidationNeeded;
    }

    /**
     * Builder class for {@link SetPreferredDataSubscriptionRequest}.
     */
    @SystemApi(client = SystemApi.Client.MODULE_LIBRARIES)
    @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
    public static final class Builder {
        private final int mSubId;
        private boolean mIsValidationNeeded = true;

        /**
         * Construct a new {@link Builder} with the specified subscription ID.
         *
         * @param subId The subscription ID.
         */
        @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
        public Builder(int subId) {
            mSubId = subId;
        }

        /**
         * Set whether validation is needed before switching cellular data.
         *
         * @param isValidationNeeded {@code true} if validation is needed, {@code false} otherwise.
         * @return The builder.
         */
        @NonNull
        @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
        public Builder setValidationNeeded(boolean isValidationNeeded) {
            mIsValidationNeeded = isValidationNeeded;
            return this;
        }

        /**
         * Build the {@link SetPreferredDataSubscriptionRequest}.
         *
         * @return The request object.
         */
        @NonNull
        @FlaggedApi(FLAG_ENABLE_ONS_MAINLINE_API)
        public SetPreferredDataSubscriptionRequest build() {
            return new SetPreferredDataSubscriptionRequest(mSubId, mIsValidationNeeded);
        }
    }
}
