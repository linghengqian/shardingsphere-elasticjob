import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.discovery.DiscoverySelectors;
import org.junit.platform.launcher.Launcher;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;

import java.io.PrintWriter;

public final class RunRepeat {
    
    public static void main(final String[] args) throws Exception {
        Launcher launcher = LauncherFactory.create();
        SummaryGeneratingListener summary = new SummaryGeneratingListener();
        TestExecutionListener progress = new TestExecutionListener() {
            
            private int done;
            
            private int failed;
            
            private final long start = System.nanoTime();
            
            @Override
            public synchronized void executionFinished(final TestIdentifier id, final TestExecutionResult result) {
                if (!id.isTest()) {
                    return;
                }
                done++;
                if (TestExecutionResult.Status.SUCCESSFUL != result.getStatus()) {
                    failed++;
                    System.out.println("FAILED #" + done + " " + id.getDisplayName() + ": " + result.getThrowable().map(Throwable::toString).orElse(""));
                }
                if (done % Integer.getInteger("progress", 100) == 0) {
                    System.out.println("progress " + done + " failed " + failed + " elapsed " + (System.nanoTime() - start) / 1_000_000_000L + "s");
                }
                System.out.flush();
            }
        };
        launcher.execute(LauncherDiscoveryRequestBuilder.request().selectors(java.util.Arrays.stream(args).map(DiscoverySelectors::selectClass).collect(java.util.stream.Collectors.toList())).build(), summary, progress);
        PrintWriter writer = new PrintWriter(System.out);
        summary.getSummary().printTo(writer);
        writer.flush();
        System.exit(0);
    }
}
