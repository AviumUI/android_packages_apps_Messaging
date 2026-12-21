/*
 * Copyright 2021 The exTHmUI Open Source Project
 * Copyright (C) 2026 The AviumUI Project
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

package com.android.messaging.receiver;

import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.widget.Toast;

import com.android.messaging.R;
import com.android.messaging.datamodel.BugleNotifications;
import com.android.messaging.datamodel.action.MarkAsReadAction;

public class CaptchaCodeReceiver extends BroadcastReceiver {

    public static final String EXTRA_CAPTCHA_CODE = "chapataCode";
    public static final String EXTRA_CONVERSATION_ID = "conversationId";
    public static final String EXTRA_NOTIFICATION_TAG = "notificationTag";

    @Override
    public void onReceive(Context context, Intent intent) {
        Bundle extras = intent.getExtras();
        if (extras == null) {
            return;
        }

        String chapataCode = extras.getString(EXTRA_CAPTCHA_CODE);
        if (!TextUtils.isEmpty(chapataCode)) {
            ClipboardManager clipboardManager =
                    (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboardManager != null) {
                clipboardManager.setPrimaryClip(ClipData.newPlainText("captcha", chapataCode));
            }
            Toast.makeText(
                    context,
                    context.getString(R.string.captcha_has_copied_toast),
                    Toast.LENGTH_SHORT).show();

            String conversationId = extras.getString(EXTRA_CONVERSATION_ID);
            String notificationTag = extras.getString(EXTRA_NOTIFICATION_TAG);

            // Immediately dismiss the Live Update / AviumIsland captcha notification
            BugleNotifications.cancelCaptchaNotification(context, conversationId, notificationTag);

            /* Mark as read */
            if (!TextUtils.isEmpty(conversationId)) {
                MarkAsReadAction.markAsRead(conversationId);
            }
        }
    }
}
