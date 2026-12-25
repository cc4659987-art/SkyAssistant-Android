package com.sky.assistant;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.provider.Settings;
import java.util.ArrayList;
import java.util.List;

/** Finds launchable apps with PackageManager, fresh on every command. */
final class AppLauncher {
    static final class Result {
        final String name;    // what to show and say
        final Intent intent;  // null if not found or ambiguous
        final boolean ambiguous;
        Result(String name, Intent intent, boolean ambiguous) {
            this.name = name; this.intent = intent; this.ambiguous = ambiguous;
        }
    }

    static Result find(Context c, String wanted) {
        PackageManager pm = c.getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(launcher, 0);
        List<String> labels = new ArrayList<>();
        for (ResolveInfo r : apps) labels.add(r.loadLabel(pm).toString());

        String key = AppMatcher.squash(wanted.replaceAll("(?i)\\s+(app|application)$", ""));
        if (key.equals("settings")) return new Result("Settings", new Intent(Settings.ACTION_SETTINGS), false);

        List<Integer> found = AppMatcher.match(wanted, labels);
        if (found.size() == 1) return app(apps.get(found.get(0)), labels.get(found.get(0)));
        if (found.size() > 1) return new Result(wanted, null, true);

        // "Gallery" has a different name on many phones: ask Android for the gallery app.
        if (key.equals("gallery")) {
            Intent gallery = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY);
            if (!pm.queryIntentActivities(gallery, 0).isEmpty()) return new Result("Gallery", gallery, false);
            found = AppMatcher.match("Photos", labels);
            if (!found.isEmpty()) return app(apps.get(found.get(0)), labels.get(found.get(0)));
        }
        return new Result(wanted, null, false);
    }

    private static Result app(ResolveInfo r, String label) {
        Intent i = new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(new ComponentName(r.activityInfo.packageName, r.activityInfo.name))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        return new Result(label, i, false);
    }
}
