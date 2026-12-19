package dev.frostguard.engine.service;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.runtime.WorkspacePaths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TelegramBotServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void standardQueueExcludesCustomTaskPlaceholder() {
        assertFalse(TelegramBotService.isStandardQueueTask(TpDailyTaskEnum.CUSTOM_TASK));
        assertTrue(TelegramBotService.isStandardQueueTask(TpDailyTaskEnum.INITIALIZE));
    }

    @Test
    void logDownloadUsesTheSelectedWorkspace() {
        String previous = System.getProperty(WorkspacePaths.WORKSPACE_PROPERTY);
        try {
            System.setProperty(WorkspacePaths.WORKSPACE_PROPERTY, tempDir.toString());
            assertEquals(tempDir.resolve("logs/frostguard.log").toAbsolutePath(),
                    TelegramBotService.currentLogPath());
        } finally {
            if (previous == null) {
                System.clearProperty(WorkspacePaths.WORKSPACE_PROPERTY);
            } else {
                System.setProperty(WorkspacePaths.WORKSPACE_PROPERTY, previous);
            }
        }
    }

    @Test
    void keywordMatchingDoesNotConfuseStatusAndStats() {
        assertTrue(TelegramBotService.textContainsKeyword("status", "status"));
        assertTrue(TelegramBotService.textContainsKeyword("📈 status", "status"));
        assertTrue(TelegramBotService.textContainsKeyword("stats", "stats"));
        assertFalse(TelegramBotService.textContainsKeyword("/stats", "status"));
        assertFalse(TelegramBotService.textContainsKeyword("status", "stats"));
        assertTrue(TelegramBotService.textContainsKeyword("/status", "status"));
    }

    @Test
    void normalizeIncomingCommandStripsBotUsernameSuffix() {
        assertEquals("/status", TelegramBotService.normalizeIncomingCommand("/status@FrostguardBot"));
        assertEquals("/status extra", TelegramBotService.normalizeIncomingCommand("/status@FrostguardBot extra"));
        assertEquals("ℹ️ status", TelegramBotService.normalizeIncomingCommand("ℹ️ STATUS"));
    }

    @Test
    void recentKeyboardLabelMatchesTheRecentKeyword() {
        assertTrue(TelegramBotService.textContainsKeyword(
                TelegramBotService.normalizeIncomingCommand("🕘 RECENT"), "recent"));
    }

    @Test
    void recentAccountFilterPrefersAnExactNameAndRejectsAmbiguousPartials() {
        AccountDescriptor farm = account(1L, "Farm");
        AccountDescriptor farmTwo = account(2L, "Farm Two");
        AccountDescriptor main = account(3L, "Main Account");
        List<AccountDescriptor> accounts = List.of(farm, farmTwo, main);

        assertSame(farm, TelegramBotService.findAccountByName(accounts, "farm"));
        assertSame(main, TelegramBotService.findAccountByName(accounts, "main"));
        assertSame(farmTwo, TelegramBotService.findAccountByName(accounts, "two"));
        assertNull(TelegramBotService.findAccountByName(List.of(farmTwo, account(4L, "Farm Three")), "farm"));
        assertNull(TelegramBotService.findAccountByName(accounts, "nobody"));
        assertNull(TelegramBotService.findAccountByName(accounts, " "));
    }

    private static AccountDescriptor account(long id, String name) {
        return new AccountDescriptor(id, name, "0", true, 100L, 30L);
    }
}
