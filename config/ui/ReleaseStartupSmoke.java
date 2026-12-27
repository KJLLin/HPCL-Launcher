// SPDX-License-Identifier: GPL-3.0-or-later
import javafx.application.Platform;
import org.jackhuang.hmcl.EntryPoint;
import org.jackhuang.hmcl.Metadata;
import org.jackhuang.hmcl.ui.Controllers;
import java.util.concurrent.*;

public final class ReleaseStartupSmoke {
    private static boolean checkWindow() throws Exception {
        FutureTask<Boolean> task = new FutureTask<>(() -> {
            var stage = Controllers.getStage();
            if (stage == null || !stage.isShowing() || stage.getScene() == null) return false;
            var root = stage.getScene().getRoot();
            if (root.lookup(".hpcl-topbar-nav") == null) return false;
            System.out.println("Release UI visible: " + stage.getTitle() + " " + stage.getWidth() + "x" + stage.getHeight());
            return stage.getWidth() > 500 && stage.getHeight() > 400;
        });
        Platform.runLater(task);
        return task.get(8, TimeUnit.SECONDS);
    }
    private static void verify() throws Exception {
        if (!"3.17.2".equals(Metadata.VERSION)) throw new AssertionError("Incorrect metadata version");
        var newer = Class.forName("org.jackhuang.hmcl.upgrade.HPCLUpdateManager").getDeclaredMethod("isNewerTag", String.class);
        newer.setAccessible(true);
        if ((boolean)newer.invoke(null, "v3.17.2") || (boolean)newer.invoke(null, "v3.17.1.4")
                || !(boolean)newer.invoke(null, "v3.17.3"))
            throw new AssertionError("Stable release update comparison failed");
        for (int i = 0; i < 180; i++) {
            Thread.sleep(100);
            try {
                if (checkWindow()) {
                    System.out.println("Release startup and update version PASS");
                    return;
                }
            } catch (IllegalStateException notStarted) {
                // JavaFX toolkit has not started yet.
            }
        }
        throw new AssertionError("The launcher's main window was not displayed");
    }
    public static void main(String[] args) {
        Thread observer = new Thread(() -> {
            try { verify(); System.exit(0); }
            catch (Throwable t) { t.printStackTrace(); System.exit(1); }
        });
        observer.setDaemon(true);
        observer.start();
        EntryPoint.main(args);
    }
}
