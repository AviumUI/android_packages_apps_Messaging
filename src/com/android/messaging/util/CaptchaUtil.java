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

package com.android.messaging.util;

import android.content.Context;
import android.text.TextUtils;

import com.android.messaging.R;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class CaptchaUtil {

    /* 匹配度 */
    private static final int RANK_DIGITAL_6 = 4;        // 6位纯数字
    private static final int RANK_DIGITAL_4 = 3;        // 4位纯数字
    private static final int RANK_DIGITAL_OTHERS = 2;   // 纯数字
    private static final int RANK_DIGITAL_LETTERS = 1;  // 数字 + 字母
    private static final int RANK_NONE = -1;            // 不是验证码

    private static final Pattern URL_REGEX = Pattern.compile("[a-zA-Z]+://\\S*");

    /* 提取验证码的正则 */
    private static final Pattern CODE_REGEX =
            Pattern.compile("(?<![a-zA-Z0-9])[a-zA-Z0-9]{4,8}(?![a-zA-Z0-9])");

    private static final Pattern ASCII_WORD_REGEX = Pattern.compile("^[a-zA-Z]+$");

    private static final class Candidate {
        final String code;
        final int start;
        final int end;

        Candidate(String code, int start, int end) {
            this.code = code;
            this.start = start;
            this.end = end;
        }
    }

    public static String getCaptcha(Context context, String content) {
        if (context == null || TextUtils.isEmpty(content)) {
            return null;
        }

        final String cleaned = URL_REGEX.matcher(content).replaceAll("");

        final BuglePrefs prefs = BuglePrefs.getApplicationPrefs();
        if (prefs == null) {
            return null;
        }

        final String enableKey = context.getResources().getString(R.string.captcha_detector_key);
        final boolean defValue = context.getResources().getBoolean(R.bool.captcha_detector_default);
        if (!prefs.getBoolean(enableKey, defValue)) {
            return null;
        }

        final String keywordsKey = context.getResources().getString(R.string.captcha_keywords_key);
        final String defKeywords =
                context.getResources().getString(R.string.captcha_keywords_default);

        String keyWordText = prefs.getString(keywordsKey, defKeywords);
        if (TextUtils.isEmpty(keyWordText)) {
            keyWordText = defKeywords;
        }

        final String[] keyWords = keyWordText.split("\n");
        final List<Integer> keywordPositions = findKeywordPositions(cleaned, keyWords);
        if (keywordPositions.isEmpty()) {
            return null;
        }

        final Matcher captchaMatcher = CODE_REGEX.matcher(cleaned);
        final List<Candidate> candidates = new ArrayList<>();
        while (captchaMatcher.find()) {
            final int start = captchaMatcher.start();
            final int end = captchaMatcher.end();
            final String group = captchaMatcher.group();
            if (!isLikelyNonCaptcha(cleaned, group, start, end)) {
                candidates.add(new Candidate(group, start, end));
            }
        }
        if (candidates.isEmpty()) {
            return null;
        }

        int maxRank = RANK_NONE;
        int minDistance = Integer.MAX_VALUE;
        String curCode = null;

        for (Candidate candidate : candidates) {
            final int curRank = getMatchRank(candidate.code);
            if (curRank == RANK_NONE) {
                continue;
            }
            final int curDistance = getMinDistanceToKeywords(keywordPositions, candidate.start);
            if (curRank > maxRank) {
                maxRank = curRank;
                minDistance = curDistance;
                curCode = candidate.code;
            } else if (curRank == maxRank && curDistance < minDistance) {
                minDistance = curDistance;
                curCode = candidate.code;
            }
        }

        return curCode;
    }

    private static List<Integer> findKeywordPositions(String content, String[] keywords) {
        final List<Integer> positions = new ArrayList<>();
        final String contentLower = content.toLowerCase(Locale.ROOT);
        for (String rawWord : keywords) {
            if (rawWord == null) {
                continue;
            }
            final String word = rawWord.trim();
            if (TextUtils.isEmpty(word)) {
                continue;
            }
            if (ASCII_WORD_REGEX.matcher(word).matches()) {
                // Match pure-ASCII keywords case-insensitively on letter boundaries
                // so "PIN" does not false-match "shipping" and "code" matches "Code"/"CODE".
                final Pattern p = Pattern.compile(
                        "(?<![a-zA-Z])" + Pattern.quote(word) + "(?![a-zA-Z])",
                        Pattern.CASE_INSENSITIVE);
                final Matcher m = p.matcher(content);
                while (m.find()) {
                    positions.add(m.start());
                }
            } else {
                final String wordLower = word.toLowerCase(Locale.ROOT);
                int idx = contentLower.indexOf(wordLower);
                while (idx >= 0) {
                    positions.add(idx);
                    idx = contentLower.indexOf(wordLower, idx + wordLower.length());
                }
            }
        }
        return positions;
    }

    /**
     * Filters out obvious non-OTP tokens such as monetary amounts, dates/years,
     * hyphenated phone number segments, and bank card / phone tail digits.
     */
    private static boolean isLikelyNonCaptcha(String content, String code, int start, int end) {
        // Preceded by a currency symbol (e.g., ¥1000, $2026)
        if (start > 0) {
            final char prev = content.charAt(start - 1);
            if (prev == '¥' || prev == '￥' || prev == '$' || prev == '€' || prev == '£') {
                return true;
            }
            // Decimal fraction or amount (e.g., 1000.00 or 3.1415)
            if (prev == '.' && start >= 2 && Character.isDigit(content.charAt(start - 2))) {
                return true;
            }
            // Part of a hyphenated phone number (e.g., 400-800-8888, 010-12345678).
            // Note: allows letter prefixes like Google's "G-123456".
            if (prev == '-' && start >= 2 && Character.isDigit(content.charAt(start - 2))) {
                return true;
            }
            // Bank card / phone tail digits (e.g., 尾号8888)
            if (start >= 2 && "尾号".equals(content.substring(start - 2, start))) {
                return true;
            }
        }

        if (end < content.length()) {
            final char next = content.charAt(end);
            // Decimal amount (e.g., 1000.00)
            if (next == '.' && end + 1 < content.length()
                    && Character.isDigit(content.charAt(end + 1))) {
                return true;
            }
            // Year (e.g., 2026年) or ISO/slash date (e.g., 2026-12-21, 2026/12/21)
            if (code.length() == 4 && (code.startsWith("19") || code.startsWith("20"))) {
                if (next == '年') {
                    return true;
                }
                if ((next == '-' || next == '/') && end + 2 < content.length()
                        && Character.isDigit(content.charAt(end + 1))) {
                    return true;
                }
            }
            // Hyphenated phone segment followed by >=3 digits (e.g., 4008-800-8888)
            if (next == '-' && end + 3 < content.length()
                    && Character.isDigit(content.charAt(end + 1))
                    && Character.isDigit(content.charAt(end + 2))
                    && Character.isDigit(content.charAt(end + 3))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 取得匹配度
     */
    private static int getMatchRank(String matchedStr) {
        if (matchedStr.matches("^[0-9]{6}$"))
            return RANK_DIGITAL_6;
        if (matchedStr.matches("^[0-9]{4}$"))
            return RANK_DIGITAL_4;
        if (matchedStr.matches("^[0-9]*$"))
            return RANK_DIGITAL_OTHERS;
        if (matchedStr.matches("^[a-zA-Z]*$"))
            return RANK_NONE;
        return RANK_DIGITAL_LETTERS;
    }

    /**
     * 计算验证码与最近关键字的距离
     */
    private static int getMinDistanceToKeywords(List<Integer> keywordPositions, int codeStart) {
        int minDistance = Integer.MAX_VALUE;
        for (int keywordIdx : keywordPositions) {
            final int dist = Math.abs(keywordIdx - codeStart);
            if (dist < minDistance) {
                minDistance = dist;
            }
        }
        return minDistance;
    }

}
