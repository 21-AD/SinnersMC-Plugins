package dev.sinnerchat.chat;

import dev.sinnerchat.SinnerChatPlugin;
import dev.sinnerchat.api.CurrencyPayment;
import dev.sinnerchat.profile.ChatProfileStore;
import net.kyori.adventure.text.Component;
import org.bukkit.command.Command;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class ChatColorPurchaseTest {
    private SinnerChatPlugin plugin;
    private ChatProfileStore profiles;
    private Player player;
    private Command command;
    private CurrencyPayment coins;
    private CurrencyPayment credits;
    private UUID id;
    private YamlConfiguration config;

    @BeforeEach
    void setUp() {
        plugin = mock(SinnerChatPlugin.class);
        profiles = mock(ChatProfileStore.class);
        player = mock(Player.class);
        command = mock(Command.class);
        coins = mock(CurrencyPayment.class);
        credits = mock(CurrencyPayment.class);
        id = UUID.randomUUID();
        config = new YamlConfiguration();
        config.set("chat.default-color", "white");
        config.set("chat-colors.aqua.display-name", "Aqua");
        config.set("chat-colors.aqua.cost-credits", 25);
        config.set("chat-colors.aqua.cost-coins", 50);
        when(plugin.getConfig()).thenReturn(config);
        MiniMessageChatFormatter formatter = mock(MiniMessageChatFormatter.class);
        when(plugin.formatter()).thenReturn(formatter);
        when(formatter.deserialize(anyString())).thenAnswer(invocation -> Component.text((String) invocation.getArgument(0)));
        when(plugin.profiles()).thenReturn(profiles);
        when(plugin.currencyPayment(true)).thenReturn(coins);
        when(plugin.currencyPayment(false)).thenReturn(credits);
        when(player.getUniqueId()).thenReturn(id);
        when(command.getName()).thenReturn("chatcolor");
        when(profiles.get(id)).thenReturn(new ChatProfileStore.ChatProfile("", "", "", Set.of()));
        when(profiles.unlockChatColor(id, "aqua")).thenReturn(true);
    }

    @Test
    void selectedCurrencyAloneIsCharged() {
        when(coins.withdraw(player, 50)).thenReturn(success());
        buy("coins");
        verify(coins).withdraw(player, 50);
        verifyNoInteractions(credits);
        verify(profiles).unlockChatColor(id, "aqua");
    }

    @Test
    void failedDebitDoesNotUnlock() {
        when(coins.withdraw(player, 50)).thenReturn(new CurrencyPayment.Result(false, "Insufficient funds"));
        buy("coins");
        verify(profiles, never()).unlockChatColor(id, "aqua");
        verify(coins, never()).deposit(any(Player.class), anyDouble());
    }

    @Test
    void savingFailureRefundsTheSelectedCurrency() {
        when(coins.withdraw(player, 50)).thenReturn(success());
        when(coins.deposit(player, 50)).thenReturn(success());
        when(profiles.unlockChatColor(id, "aqua")).thenReturn(false);
        buy("coins");
        verify(coins).deposit(player, 50);
        verifyNoInteractions(credits);
    }

    @Test
    void missingCoinPriceNeverBecomesFree() {
        config.set("chat-colors.aqua.cost-coins", null);
        buy("coins");
        verifyNoInteractions(coins, credits);
        verify(profiles, never()).unlockChatColor(id, "aqua");
    }

    private void buy(String currency) {
        new SinnerChatCommand(plugin).onCommand(player, command, "chatcolor", new String[] {"buy", "aqua", currency});
    }

    private CurrencyPayment.Result success() {
        return new CurrencyPayment.Result(true, "");
    }
}
