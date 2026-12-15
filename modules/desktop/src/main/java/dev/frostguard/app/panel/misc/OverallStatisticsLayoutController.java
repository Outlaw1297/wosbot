package dev.frostguard.app.panel.misc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.ProfilesData;
import dev.frostguard.engine.service.ProfileService;
import dev.frostguard.engine.service.StatisticsService;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TitledPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * Workspace-wide statistics view. Aggregates every profile's persisted
 * STATISTICS_JSON_STRING into summary cards, account rankings, task totals,
 * and activity counters.
 */
public class OverallStatisticsLayoutController {

    @FXML private Button btnRefresh;
    @FXML private Label lblOutcomeNote;
    @FXML private HBox hboxSummaryCards;
    @FXML private TableView<OverallStatisticsAggregator.AccountRankingRow> tableAccounts;
    @FXML private TableColumn<OverallStatisticsAggregator.AccountRankingRow, String> colAccountName;
    @FXML private TableColumn<OverallStatisticsAggregator.AccountRankingRow, Number> colAccountRuns;
    @FXML private TableColumn<OverallStatisticsAggregator.AccountRankingRow, Number> colAccountSuccess;
    @FXML private TableColumn<OverallStatisticsAggregator.AccountRankingRow, Number> colAccountFailed;
    @FXML private TableColumn<OverallStatisticsAggregator.AccountRankingRow, String> colAccountTime;
    @FXML private TableColumn<OverallStatisticsAggregator.AccountRankingRow, Number> colAccountActions;
    @FXML private TableView<OverallStatisticsAggregator.AggregatedTaskRow> tableTasks;
    @FXML private TableColumn<OverallStatisticsAggregator.AggregatedTaskRow, String> colTaskName;
    @FXML private TableColumn<OverallStatisticsAggregator.AggregatedTaskRow, Number> colRuns;
    @FXML private TableColumn<OverallStatisticsAggregator.AggregatedTaskRow, Number> colSuccess;
    @FXML private TableColumn<OverallStatisticsAggregator.AggregatedTaskRow, Number> colFailed;
    @FXML private TableColumn<OverallStatisticsAggregator.AggregatedTaskRow, String> colAvgTime;
    @FXML private TableColumn<OverallStatisticsAggregator.AggregatedTaskRow, String> colTotalTime;
    @FXML private TableColumn<OverallStatisticsAggregator.AggregatedTaskRow, String> colAvgOcr;
    @FXML private TableColumn<OverallStatisticsAggregator.AggregatedTaskRow, String> colAvgImg;
    @FXML private TableColumn<OverallStatisticsAggregator.AggregatedTaskRow, String> colLastRun;
    @FXML private VBox vboxCounterSections;
    @FXML private Label lblNoData;

    @FXML
    private void initialize() {
        colAccountName.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().accountName()));
        colAccountRuns.setCellValueFactory(cell -> new SimpleIntegerProperty(cell.getValue().runs()));
        colAccountSuccess.setCellValueFactory(cell -> new SimpleIntegerProperty(cell.getValue().successes()));
        colAccountFailed.setCellValueFactory(cell -> new SimpleIntegerProperty(cell.getValue().failures()));
        colAccountTime.setCellValueFactory(cell -> new SimpleStringProperty(
                OverallStatisticsAggregator.formatDuration(cell.getValue().totalTimeMs())));
        colAccountActions.setCellValueFactory(cell -> new SimpleIntegerProperty(cell.getValue().actions()));

        colTaskName.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().taskName()));
        colRuns.setCellValueFactory(cell -> new SimpleIntegerProperty(cell.getValue().runs()));
        colSuccess.setCellValueFactory(cell -> new SimpleIntegerProperty(cell.getValue().successes()));
        colFailed.setCellValueFactory(cell -> new SimpleIntegerProperty(cell.getValue().failures()));
        colAvgTime.setCellValueFactory(cell -> new SimpleStringProperty(
                String.format("%.2f", cell.getValue().averageTimeMs() / 1000.0)));
        colTotalTime.setCellValueFactory(cell -> new SimpleStringProperty(
                String.format("%.2f", cell.getValue().totalTimeMs() / 1000.0)));
        colAvgOcr.setCellValueFactory(cell -> new SimpleStringProperty(
                String.format("%.2f", cell.getValue().averageOcrFailures())));
        colAvgImg.setCellValueFactory(cell -> new SimpleStringProperty(
                String.format("%.2f", cell.getValue().averageImgFailures())));
        colLastRun.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().lastRun()));

        refreshStatisticsView();
    }

    @FXML
    private void handleRefresh(ActionEvent event) {
        refreshStatisticsView();
    }

    private void refreshStatisticsView() {
        List<OverallStatisticsAggregator.ProfileMetricsSource> sources = loadSources();
        OverallStatisticsAggregator.OverallSnapshot snapshot = OverallStatisticsAggregator.aggregate(sources);

        hboxSummaryCards.getChildren().clear();
        vboxCounterSections.getChildren().clear();
        tableAccounts.getItems().clear();
        tableTasks.getItems().clear();

        boolean empty = snapshot.summary().totalRuns() == 0
                && snapshot.summary().totalActions() == 0
                && snapshot.tasks().isEmpty();
        lblNoData.setVisible(empty);
        lblNoData.setManaged(empty);
        tableAccounts.setVisible(!empty);
        tableAccounts.setManaged(!empty);
        tableTasks.setVisible(!empty);
        tableTasks.setManaged(!empty);

        if (empty) {
            return;
        }

        buildSummaryCards(snapshot.summary());
        tableAccounts.setItems(FXCollections.observableArrayList(snapshot.accountsByTime()));
        tableTasks.setItems(FXCollections.observableArrayList(snapshot.tasks()));
        buildGroupedCounters(snapshot.counters());
    }

    private List<OverallStatisticsAggregator.ProfileMetricsSource> loadSources() {
        List<AccountDescriptor> accounts = ProfileService.obtain().fetchAllAccounts();
        List<OverallStatisticsAggregator.ProfileMetricsSource> sources = new ArrayList<>();
        if (accounts == null) {
            return sources;
        }
        StatisticsService statistics = StatisticsService.obtain();
        for (AccountDescriptor account : accounts) {
            if (account == null) {
                continue;
            }
            String name = account.getName() == null || account.getName().isBlank()
                    ? "Profile " + account.getId()
                    : account.getName();
            ProfilesData stats = statistics.loadMetrics(account);
            sources.add(new OverallStatisticsAggregator.ProfileMetricsSource(name, stats));
        }
        return sources;
    }

    private void buildSummaryCards(OverallStatisticsAggregator.SummaryTotals summary) {
        hboxSummaryCards.getChildren().addAll(
                createSummaryCard("Total Runs", String.valueOf(summary.totalRuns()), "#4fc3f7"),
                createSummaryCard("Success", String.valueOf(summary.totalSuccesses()), "#81c784"),
                createSummaryCard("Failed", String.valueOf(summary.totalFailures()), "#e57373"),
                createSummaryCard("Total Time",
                        OverallStatisticsAggregator.formatDuration(summary.totalTimeMs()), "#aed581"),
                createSummaryCard("Avg OCR Fail",
                        String.format("%.2f", summary.averageOcrFailures()), "#ffb74d"),
                createSummaryCard("Avg Img Fail",
                        String.format("%.2f", summary.averageImgFailures()), "#ff8a65"),
                createSummaryCard("Actions", String.valueOf(summary.totalActions()), "#ba68c8")
        );
    }

    private VBox createSummaryCard(String title, String value, String accentColor) {
        VBox card = new VBox(4);
        card.setAlignment(Pos.CENTER);
        card.getStyleClass().add("stat-summary-card");
        HBox.setHgrow(card, Priority.ALWAYS);

        Label lblTitle = new Label(title.toUpperCase());
        lblTitle.getStyleClass().add("stat-title");

        Label lblValue = new Label(value);
        lblValue.getStyleClass().add("stat-value");
        lblValue.setStyle("-fx-text-fill: " + accentColor + ";");

        card.getChildren().addAll(lblTitle, lblValue);
        return card;
    }

    private void buildGroupedCounters(Map<String, Integer> customCounters) {
        Map<String, Map<String, Integer>> grouped = OverallStatisticsAggregator.groupCounters(customCounters);
        for (String category : StatisticsDisplayCategories.CATEGORY_ORDER) {
            Map<String, Integer> counters = grouped.get(category);
            if (counters == null || counters.isEmpty()) {
                continue;
            }

            FlowPane flowPane = new FlowPane();
            flowPane.setHgap(12);
            flowPane.setVgap(12);
            flowPane.setPadding(new Insets(8));
            for (Map.Entry<String, Integer> entry : counters.entrySet()) {
                flowPane.getChildren().add(createCounterCard(entry.getKey(), entry.getValue()));
            }

            TitledPane titledPane = new TitledPane(category + " (" + counters.size() + ")", flowPane);
            titledPane.setExpanded(true);
            titledPane.setCollapsible(true);
            titledPane.getStyleClass().add("stat-titled-pane");
            vboxCounterSections.getChildren().add(titledPane);
        }
    }

    private VBox createCounterCard(String name, Integer value) {
        VBox card = new VBox();
        card.setSpacing(6);
        card.getStyleClass().add("stat-counter-card");
        card.setAlignment(Pos.CENTER);

        Label lblName = new Label(name);
        lblName.getStyleClass().add("counter-name");
        lblName.setWrapText(true);
        lblName.setAlignment(Pos.CENTER);

        Label lblValue = new Label(String.valueOf(value));
        lblValue.getStyleClass().add("counter-value");

        card.getChildren().addAll(lblName, lblValue);
        return card;
    }
}
