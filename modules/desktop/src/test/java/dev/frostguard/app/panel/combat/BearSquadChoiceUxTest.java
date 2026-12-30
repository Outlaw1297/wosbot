package dev.frostguard.app.panel.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.app.panel.profile.ConfigAux;
import dev.frostguard.app.panel.profile.ProfileAux;
import dev.frostguard.app.shared.JavaFxToolkit;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;

class BearSquadChoiceUxTest {

    @BeforeAll
    static void startJavaFx() throws Exception {
        JavaFxToolkit.start();
    }

    @Test
    void savesTheChoiceBeforeTurningTheTaskOn() throws Exception {
        onFxThread(() -> {
            View view = new View(false, false);
            view.answer = Optional.of(true);

            view.box.setSelected(true);

            assertEquals(List.of("BEAR_SQUADS_REPEAT_BOOL=true", "BEAR_SQUADS_ENABLED_BOOL=true"), view.changes);
            assertTrue(view.days.isVisible());

            view.changes.clear();
            view.box.setSelected(false);
            assertEquals(List.of("BEAR_SQUADS_ENABLED_BOOL=false"), view.changes);
        });
    }

    @Test
    void aSingleBuildHidesTheDays() throws Exception {
        onFxThread(() -> {
            View view = new View(false, true);
            view.answer = Optional.of(false);

            view.box.setSelected(true);

            assertEquals(List.of("BEAR_SQUADS_REPEAT_BOOL=false", "BEAR_SQUADS_ENABLED_BOOL=true"), view.changes);
            assertFalse(view.days.isVisible());
            assertEquals("Builds the squads once, then turns itself off.", view.frequency.getText());
        });
    }

    @Test
    void cancellingLeavesTheTaskOff() throws Exception {
        onFxThread(() -> {
            View view = new View(false, false);

            view.box.setSelected(true);

            assertFalse(view.box.isSelected());
            assertEquals(1, view.questions);
            assertEquals(List.of(), view.changes);
        });
    }

    @Test
    void loadingAnAccountNeitherAsksNorSaves() throws Exception {
        onFxThread(() -> {
            View view = new View(true, true);

            assertTrue(view.box.isSelected() && view.days.isVisible());
            view.load(false, true);
            assertFalse(view.box.isSelected());
            assertEquals(0, view.questions);
            assertEquals(List.of(), view.changes);
        });
    }

    private static final class View {
        private final List<String> changes = new ArrayList<>();
        private final BearTrapLayoutController controller = new BearTrapLayoutController() {
            @Override
            protected Optional<Boolean> askWhetherSquadsRepeat() {
                questions++;
                return answer;
            }
        };
        private final CheckBox box;
        private final Node days;
        private final Label frequency;
        private Optional<Boolean> answer = Optional.empty();
        private int questions;

        private View(boolean enabled, boolean repeat) throws Exception {
            FXMLLoader loader = new FXMLLoader(
                    BearTrapLayoutController.class.getResource("/layout/BearTrapLayout.fxml"));
            loader.setController(controller);
            loader.load();
            box = (CheckBox) loader.getNamespace().get("checkBoxBuildSquads");
            days = (Node) loader.getNamespace().get("boxSquadDays");
            frequency = (Label) loader.getNamespace().get("labelSquadFrequency");
            controller.attachProfileListener((key, value) -> changes.add(key.name() + "=" + value));
            load(enabled, repeat);
        }

        private void load(boolean enabled, boolean repeat) {
            ProfileAux profile = new ProfileAux(1L, "Test", "1", true, 50L, "", 0L);
            profile.setConfigs(List.of(
                    new ConfigAux(ConfigurationKeyEnum.BEAR_SQUADS_ENABLED_BOOL.name(), String.valueOf(enabled)),
                    new ConfigAux(ConfigurationKeyEnum.BEAR_SQUADS_REPEAT_BOOL.name(), String.valueOf(repeat))));
            controller.onProfileLoad(profile);
        }
    }

    private interface Action {
        void run() throws Exception;
    }

    private static void onFxThread(Action action) throws Exception {
        CompletableFuture<Void> done = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                action.run();
                done.complete(null);
            } catch (Throwable failure) {
                done.completeExceptionally(failure);
            }
        });
        done.get(30, TimeUnit.SECONDS);
    }
}
