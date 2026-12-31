package dev.frostguard.app.panel.alliance;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.app.panel.profile.IProfileLoadListener;
import dev.frostguard.app.panel.profile.ProfileAux;
import dev.frostguard.engine.schedule.TaskQueue;
import dev.frostguard.engine.service.ScheduleService;
import dev.frostguard.tasks.alliance.AllianceScoutRuns;
import dev.frostguard.tasks.alliance.AllianceScoutRuns.CityResult;
import dev.frostguard.tasks.alliance.AllianceScoutRuns.Event;
import dev.frostguard.tasks.alliance.AllianceScoutRuns.Order;
import dev.frostguard.tasks.alliance.AllianceScoutRuns.State;
import dev.frostguard.tasks.alliance.ScoutReport;
import dev.frostguard.tasks.alliance.ScoutReport.TroopType;
import dev.frostguard.tasks.alliance.ScoutTarget;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;

/** Starts one scouting run for the selected profile and shows what it found. */
public final class AllianceScoutLayoutController implements IProfileLoadListener {

    private static final int LEVELS_BEFORE_FIRE_CRYSTAL = 30;
    private static final int FIRE_CRYSTAL_LEVELS = 10;
    private static final int DEFAULT_MINIMUM_LEVEL = LEVELS_BEFORE_FIRE_CRYSTAL + 5;
    private static final int TAG_LENGTH = 3;
    private static final int TOP_LEVELS = 3;

    private final Map<Long, Event> lastEvents = new HashMap<>();
    private ProfileAux currentProfile;

    @FXML private TextField textAllianceTag;
    @FXML private ComboBox<Integer> comboMinimumLevel;
    @FXML private TextArea textTargets;
    @FXML private Label labelTargets;
    @FXML private Label labelStatus;
    @FXML private Label labelFile;
    @FXML private Button buttonScout;
    @FXML private TableView<CityResult> tableResults;

    @FXML
    private void initialize() {
        List<Integer> levels = new ArrayList<>(List.of(0));
        for (int level = 1; level <= FIRE_CRYSTAL_LEVELS; level++) {
            levels.add(LEVELS_BEFORE_FIRE_CRYSTAL + level);
        }
        comboMinimumLevel.setItems(FXCollections.observableArrayList(levels));
        comboMinimumLevel.setConverter(new javafx.util.StringConverter<>() {
            @Override
            public String toString(Integer level) {
                return level == null ? "" : levelName(level);
            }

            @Override
            public Integer fromString(String name) {
                return levels.stream().filter(level -> levelName(level).equals(name)).findFirst().orElse(null);
            }
        });
        comboMinimumLevel.setValue(DEFAULT_MINIMUM_LEVEL);
        textTargets.textProperty().addListener((observable, previous, text) -> describeTargets(text));
        describeTargets("");
        addColumns();
        labelFile.setText("");
        updateAvailability();
        AllianceScoutRuns.addListener(event -> Platform.runLater(() -> onEvent(event)));
        ScheduleService.obtain().addEngineObserver(state -> Platform.runLater(this::updateAvailability));
    }

    static String levelName(int level) {
        return level <= 0 ? "Any level" : level <= LEVELS_BEFORE_FIRE_CRYSTAL ? "Level " + level
                : "FC" + (level - LEVELS_BEFORE_FIRE_CRYSTAL);
    }

    private void addColumns() {
        addText("City", result -> result.target().toString());
        addText("Result", CityResult::outcome);
        addNumber("Troops", report -> report.total().middle());
        addNumber("Infantry", report -> report.countsByType().get(TroopType.INFANTRY));
        addNumber("Lancers", report -> report.countsByType().get(TroopType.LANCER));
        addNumber("Marksmen", report -> report.countsByType().get(TroopType.MARKSMAN));
        int highest = ScoutReport.Tier.values().length;
        for (int level = highest; level > highest - TOP_LEVELS; level--) {
            int shown = level;
            addNumber("T" + level, report -> report.troops().stream()
                    .filter(line -> line.tier().level() == shown).mapToLong(line -> line.count().middle()).sum());
        }
        addText("Reinforced", result -> result.report() == null ? "" : result.report().reinforced() ? "Yes" : "No");
    }

    private void addText(String title, Function<CityResult, String> value) {
        TableColumn<CityResult, String> column = new TableColumn<>(title);
        column.setCellValueFactory(row -> new ReadOnlyStringWrapper(value.apply(row.getValue())));
        tableResults.getColumns().add(column);
    }

    private void addNumber(String title, Function<ScoutReport, Long> value) {
        TableColumn<CityResult, Long> column = new TableColumn<>(title);
        column.setCellValueFactory(row -> new ReadOnlyObjectWrapper<>(
                row.getValue().report() == null ? null : value.apply(row.getValue().report())));
        column.setCellFactory(shown -> new javafx.scene.control.TableCell<>() {
            @Override
            protected void updateItem(Long number, boolean empty) {
                super.updateItem(number, empty);
                setText(empty || number == null ? "" : String.format("%,d", number));
            }
        });
        tableResults.getColumns().add(column);
    }

    private void describeTargets(String text) {
        ScoutTarget.Parsed parsed = ScoutTarget.parse(text);
        labelTargets.setText(parsed.targets().size() + " cities" + (parsed.rejectedLines().isEmpty() ? ""
                : ". Not understood: " + String.join(" | ", parsed.rejectedLines())));
    }

    @Override
    public void onProfileLoad(ProfileAux profile) {
        currentProfile = profile;
        show(profile == null ? null : lastEvents.get(profile.getId()));
        updateAvailability();
    }

    @FXML
    private void handleScout() {
        ProfileAux selected = currentProfile;
        ScoutTarget.Parsed parsed = ScoutTarget.parse(textTargets.getText());
        String tag = textAllianceTag.getText().strip();
        TaskQueue queue = queue();
        String problem = selected == null ? "Select a profile first."
                : queue == null ? "Start the bot first."
                : tag.length() != TAG_LENGTH ? "Enter the three-letter alliance tag, with the same capital letters."
                : !parsed.rejectedLines().isEmpty() ? "Correct the lines that were not understood first."
                : parsed.targets().isEmpty() ? "Enter at least one city." : null;
        if (problem != null) {
            labelStatus.setText(problem);
            return;
        }
        AllianceScoutRuns.order(selected.getId(), new Order(tag, comboMinimumLevel.getValue(), parsed.targets()));
        queue.runNow(TpDailyTaskEnum.ALLIANCE_SCOUT, false);
        buttonScout.setDisable(true);
        labelStatus.setText("Queued for " + selected.getName() + ".");
    }

    private void onEvent(Event event) {
        lastEvents.put(event.profileId(), event);
        if (currentProfile != null && currentProfile.getId().equals(event.profileId())) {
            show(event);
            updateAvailability();
        }
    }

    private void show(Event event) {
        tableResults.setItems(event == null ? FXCollections.observableArrayList()
                : FXCollections.observableArrayList(event.results()));
        labelStatus.setText(event == null ? "" : event.message());
        labelFile.setText(event == null || event.file() == null ? "" : "Saved to " + event.file());
    }

    private void updateAvailability() {
        Event last = currentProfile == null ? null : lastEvents.get(currentProfile.getId());
        boolean running = last != null && last.state() == State.RUNNING;
        boolean ready = queue() != null;
        buttonScout.setDisable(!ready || running);
        buttonScout.setText(!ready ? "Start Bot First" : running ? "Scouting..." : "Scout These Cities");
    }

    private TaskQueue queue() {
        if (currentProfile == null || ScheduleService.obtain().getCoordinator() == null) {
            return null;
        }
        TaskQueue queue = ScheduleService.obtain().getCoordinator().getQueue(currentProfile.getId());
        return queue != null && queue.isActive() ? queue : null;
    }
}
