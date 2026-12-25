package com.sky.assistant;

import java.util.Arrays;
import java.util.List;

public class MatcherTest {
    static final List<String> APPS = Arrays.asList(
            "YouTube", "YouTube Music", "WhatsApp", "WhatsApp Business", "Chrome", "Google",
            "Google Maps", "Google Pay", "Photos", "Camera", "Settings", "Instagram");
    static int passed, failed;

    static void check(String said, String expected) {
        String name = AppMatcher.appName(said);
        StringBuilder got = new StringBuilder();
        if (name == null) got.append("not-open");
        else for (int i : AppMatcher.match(name, APPS)) got.append(got.length() > 0 ? "|" : "").append(APPS.get(i));
        if (got.toString().equals(expected)) passed++;
        else { failed++; System.out.println("FAIL " + said + ": expected " + expected + ", got " + got); }
    }

    public static void main(String[] args) {
        check("Open YouTube.", "YouTube");
        check("open you tube", "YouTube");
        check("Open WhatsApp", "WhatsApp");
        check("open what's app", "WhatsApp");
        check("Launch Chrome.", "Chrome");
        check("Open Settings.", "Settings");
        check("Go to Gallery.", "");          // handled by the gallery fallback in AppLauncher
        check("please open the camera app", "Camera");
        check("hey sky can you open maps for me", "Google Maps");
        check("open instagarm", "Instagram");  // swapped letters
        check("open instagran", "Instagram");
        check("open business", "WhatsApp Business");
        check("open music", "YouTube Music");
        check("open google", "Google");
        check("open Netflix", "");
        check("open app", "");
        check("search for open houses", "not-open");
        check("turn on wi-fi", "not-open");
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
