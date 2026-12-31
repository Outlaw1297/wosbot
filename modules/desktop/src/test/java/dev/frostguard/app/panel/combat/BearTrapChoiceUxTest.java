package dev.frostguard.app.panel.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.BearTrapChoiceEnum;
import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.app.panel.profile.ConfigAux;
import dev.frostguard.app.panel.profile.ProfileAux;
import dev.frostguard.app.shared.JavaFxToolkit;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;

class BearTrapChoiceUxTest {

    private final List<String> changes = new ArrayList<>();
    private BearTrapLayoutController controller;
    private ComboBox<BearTrapChoiceEnum> choice;
    private Label help;

    @BeforeAll
    static void startJavaFx() throws Exception {
        JavaFxToolkit.start();
    }

    @Test
    void loadsAndSavesTheChoice() throws Exception {
        onFxThread(() -> {
            open(true, "FALLBACK");
            assertEquals(BearTrapChoiceEnum.FALLBACK, choice.getValue());
            assertFalse(choice.isDisabled());
            assertTrue(changes.stream().noneMatch(change -> change.startsWith("BEAR_TRAP_CHOICE")));

            choice.setValue(BearTrapChoiceEnum.AUTO);
            assertTrue(changes.contains("BEAR_TRAP_CHOICE_STRING=AUTO"));
            assertTrue(help.getText().contains("48 hours"));
            assertEquals("AUTO", controller.captureRegisteredValues().get(ConfigurationKeyEnum.BEAR_TRAP_CHOICE_STRING));
        });
    }

    @Test
    void needsTakeTurns() throws Exception {
        onFxThread(() -> {
            open(false, "SELECTED");
            assertTrue(choice.isDisabled());
            assertTrue(help.getText().contains("Take turns"));
        });
    }

    @SuppressWarnings("unchecked")
    private void open(boolean turns, String saved) throws Exception {
        FXMLLoader loader = new FXMLLoader(BearTrapLayoutController.class.getResource("/layout/BearTrapLayout.fxml"));
        controller = new BearTrapLayoutController();
        loader.setController(controller);
        loader.load();
        choice = (ComboBox<BearTrapChoiceEnum>) loader.getNamespace().get("comboBoxTrapChoice");
        help = (Label) loader.getNamespace().get("labelTrapChoiceHelper");
        controller.attachProfileListener((key, value) -> changes.add(key.name() + "=" + value));
        ProfileAux profile = new ProfileAux(1L, "Test", "1", true, 50L, "", 0L);
        profile.setConfigs(List.of(
                new ConfigAux("BEAR_TRAP_EVENT_BOOL", "true"),
                new ConfigAux("BEAR_TRAP_TAKE_TURNS_BOOL", String.valueOf(turns)),
                new ConfigAux("BEAR_TRAP_SCHEDULE_DATETIME_STRING", "01-01-2027 19:00"),
                new ConfigAux("BEAR_TRAP_TIMER_2_SCHEDULE_DATETIME_STRING", "01-01-2027 02:30"),
                new ConfigAux("BEAR_TRAP_CHOICE_STRING", saved)));
        controller.onProfileLoad(profile);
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
