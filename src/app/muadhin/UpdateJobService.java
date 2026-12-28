package app.muadhin;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** Looks for a new version of the app in the background. */
public final class UpdateJobService extends JobService {
    @Override
    public boolean onStartJob(JobParameters params) {
        new Thread(() -> {
            try {
                SelfUpdate.runInBackground(getApplicationContext());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            jobFinished(params, false);
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
