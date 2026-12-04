package fr.ced.bulletintrajet;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

/** Vérifie régulièrement (toutes les 15 min environ) si un nouveau bulletin est paru. */
public class CheckJob extends JobService {
    private static final int JOB_ID = 1;

    static void schedule(Context ctx) {
        JobScheduler js = ctx.getSystemService(JobScheduler.class);
        if (js.getPendingJob(JOB_ID) != null) return;
        JobInfo info = new JobInfo.Builder(JOB_ID, new ComponentName(ctx, CheckJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(15 * 60 * 1000L)
                .setPersisted(true)
                .build();
        try {
            js.schedule(info);
        } catch (RuntimeException e) {
            // Sans vérification en arrière-plan, l'application reste utilisable.
        }
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        final Context ctx = getApplicationContext();
        new Thread(() -> {
            try {
                JSONArray a = Bulletins.fetchIndex(ctx);
                if (a.length() > 0) {
                    JSONObject b = a.getJSONObject(0);
                    String id = b.optString("id");
                    String seen = Bulletins.lastSeen(ctx);
                    if (!id.equals(seen)) {
                        if (seen != null) Bulletins.notifyNew(ctx, b);
                        Bulletins.setLastSeen(ctx, id);
                    }
                }
            } catch (Exception ignored) {
                // Pas de réseau : on réessaiera au prochain passage.
            }
            jobFinished(params, false);
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
