package dev.frostguard.app.panel.misc;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared activity-counter category labels for profile and overall statistics views.
 */
final class StatisticsDisplayCategories {

    static final Map<String, String> COUNTER_CATEGORIES = new LinkedHashMap<>();
    static {
        COUNTER_CATEGORIES.put("Arena Battles Won", "Combat");
        COUNTER_CATEGORIES.put("Arena Battles Lost", "Combat");
        COUNTER_CATEGORIES.put("Arena Gems Spent", "Combat");
        COUNTER_CATEGORIES.put("Arena Refreshes", "Combat");
        COUNTER_CATEGORIES.put("Exploration Fights Won", "Combat");
        COUNTER_CATEGORIES.put("Exploration Fights Lost", "Combat");
        COUNTER_CATEGORIES.put("Intel Beast", "Intel & Exploration");
        COUNTER_CATEGORIES.put("Intel Survivor Camps", "Intel & Exploration");
        COUNTER_CATEGORIES.put("Intel Journeys", "Intel & Exploration");
        COUNTER_CATEGORIES.put("Beast Attacks Sent", "Intel & Exploration");
        COUNTER_CATEGORIES.put("Mystery Shop Purchases", "Economy");
        COUNTER_CATEGORIES.put("Labyrinth Shop Purchases", "Economy");
        COUNTER_CATEGORIES.put("Mystery Shop Free Claims", "Economy");
        COUNTER_CATEGORIES.put("Daily Refreshes Used", "Economy");
        COUNTER_CATEGORIES.put("Alliance Shop Purchases", "Economy");
        COUNTER_CATEGORIES.put("Shared Mobilization Tasks Refreshed", "Utility");
        COUNTER_CATEGORIES.put("Gather Marches Deployed", "Economy");
        COUNTER_CATEGORIES.put("Nomadic Merchant Free Resources Claimed", "Economy");
        COUNTER_CATEGORIES.put("Nomadic Merchant VIP Points Purchased", "Economy");
        COUNTER_CATEGORIES.put("Nomadic Merchant Free Refresh Taps Dispatched", "Economy");
        COUNTER_CATEGORIES.put("Nomadic Merchant Daily Refresh Used", "Economy");
        COUNTER_CATEGORIES.put("Training Batches Started", "Training & Research");
        COUNTER_CATEGORIES.put("Research Started", "Training & Research");
        COUNTER_CATEGORIES.put("Mail Rewards Claimed", "Utility");
        COUNTER_CATEGORIES.put("Daily Missions Claimed", "Utility");
    }

    static final List<String> CATEGORY_ORDER = List.of(
            "Combat", "Intel & Exploration", "Economy", "Training & Research", "Utility", "Other");

    private StatisticsDisplayCategories() {
    }

    static String categoryFor(String counterName) {
        return COUNTER_CATEGORIES.getOrDefault(counterName, "Other");
    }
}
