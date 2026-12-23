import com.vaultbook.app.core.CaptureWait;

/** Pure-Java model of the JPEG listener/timeout race in CameraActivity. */
public class CaptureWaitTest {
    static int fails = 0;

    static void check(boolean ok, String name) {
        if (ok) System.out.println("  PASS  " + name);
        else { System.out.println("  FAIL  " + name); fails++; }
    }

    static final class FakeScheduler implements CaptureWait.Scheduler {
        long delayMs;
        Runnable task;
        int cancels;
        public void schedule(long delayMs, Runnable task) {
            if (this.task != null) throw new IllegalStateException("timeout already scheduled");
            this.delayMs = delayMs;
            this.task = task;
        }
        public void cancel(Runnable task) { cancels++; this.task = null; }
        void fire() { Runnable pending = task; if (pending != null) pending.run(); }
    }

    static final class FakeActions implements CaptureWait.Actions {
        boolean capturing = true;
        int delivered;
        int timeouts;
        String toast;
        public void onImage() { delivered++; capturing = false; }
        public void onTimeout() {
            timeouts++;
            capturing = false;
            toast = "没有取到照片";
        }
    }

    public static void main(String[] args) {
        System.out.println("== capture wait: late JPEG ==");
        FakeScheduler scheduler = new FakeScheduler();
        FakeActions actions = new FakeActions();
        CaptureWait wait = new CaptureWait(scheduler, actions);
        wait.start(2000L);
        check(scheduler.delayMs == 2000L && scheduler.task != null, "bounded 2s timeout scheduled");
        check(wait.imageArrived(), "late JPEG accepted");
        check(actions.delivered == 1 && actions.timeouts == 0, "JPEG delivered, no failure toast");
        check(scheduler.cancels == 1 && scheduler.task == null, "timeout cancelled");
        check(!actions.capturing && wait.settled(), "capturing reset after delivery");
        check(!wait.imageArrived() && actions.delivered == 1, "duplicate image ignored");

        System.out.println("== capture wait: no JPEG within timeout ==");
        scheduler = new FakeScheduler();
        actions = new FakeActions();
        wait = new CaptureWait(scheduler, actions);
        long started = System.nanoTime();
        wait.start(2000L);
        scheduler.fire();
        long elapsedMs = (System.nanoTime() - started) / 1000000L;
        check(actions.timeouts == 1 && "没有取到照片".equals(actions.toast), "timeout takes failure/toast path");
        check(!actions.capturing && wait.settled(), "capturing reset after timeout");
        check(elapsedMs < 1000L, "no hang (" + elapsedMs + "ms)");
        check(!wait.imageArrived() && actions.delivered == 0, "JPEG after timeout ignored");

        System.out.println("== capture wait: cancelled on pause ==");
        scheduler = new FakeScheduler();
        actions = new FakeActions();
        wait = new CaptureWait(scheduler, actions);
        wait.start(2000L);
        wait.cancel();
        scheduler.fire();
        check(actions.timeouts == 0 && actions.delivered == 0 && scheduler.cancels == 1,
                "pause cancels pending capture cleanly");

        System.out.println(fails == 0 ? "CAPTUREWAIT ALL PASSED" : "CAPTUREWAIT FAILURES: " + fails);
        if (fails != 0) System.exit(1);
    }
}
