package com.example.notifly;

import com.example.notifly.models.Message;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AgreementDetector {

    private static final String[] KEYWORDS = {"meet", "see you", "at", "tomorrow", "today"};
    private static final Pattern TIME_PATTERN = Pattern.compile("\\b(\\d{1,2}):(\\d{2})\\b");

    public static Agreement detectAgreement(List<Message> messages) {
        for (Message message : messages) {
            String text = message.getText().toLowerCase();
            boolean hasKeyword = false;
            for (String keyword : KEYWORDS) {
                if (text.contains(keyword)) {
                    hasKeyword = true;
                    break;
                }
            }
            if (!hasKeyword) continue;

            Matcher matcher = TIME_PATTERN.matcher(text);
            if (matcher.find()) {
                try {
                    String hour = matcher.group(1);
                    String minute = matcher.group(2);
                    Calendar calendar = Calendar.getInstance();

                    if (text.contains("tomorrow")) {
                        calendar.add(Calendar.DAY_OF_YEAR, 1);
                    }

                    calendar.set(Calendar.HOUR_OF_DAY, Integer.parseInt(hour));
                    calendar.set(Calendar.MINUTE, Integer.parseInt(minute));
                    calendar.set(Calendar.SECOND, 0);
                    calendar.set(Calendar.MILLISECOND, 0);

                    long eventTimeMillis = calendar.getTimeInMillis();
                    String title = "Meeting reminder from chat";
                    return new Agreement(title, eventTimeMillis);
                } catch (Exception e) {
                    continue;
                }
            }
        }
        return null;
    }

    public static class Agreement {
        public String title;
        public long eventTimeMillis;

        public Agreement(String title, long eventTimeMillis) {
            this.title = title;
            this.eventTimeMillis = eventTimeMillis;
        }
    }
}