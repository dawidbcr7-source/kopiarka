package pl.kopiarka;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardDisplaySlot;
import net.minecraft.scoreboard.ScoreboardEntry;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.Team;
import net.minecraft.text.Text;
import net.minecraft.text.TextCodecs;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;

public class Kopiarka implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        KeyBinding klawisz = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.kopiarka.zapisz", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_K, "key.categories.kopiarka"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (klawisz.wasPressed()) zapisz(client);
        });
    }

    private void zapisz(MinecraftClient client) {
        if (client.world == null || client.player == null) return;
        Scoreboard tablica = client.world.getScoreboard();

        // Najpierw sidebar w kolorze drużyny gracza, potem zwykły (tak jak w grze)
        ScoreboardObjective cel = null;
        Team druzyna = tablica.getScoreHolderTeam(client.player.getNameForScoreboard());
        if (druzyna != null) {
            ScoreboardDisplaySlot slot = ScoreboardDisplaySlot.fromFormatting(druzyna.getColor());
            if (slot != null) cel = tablica.getObjectiveForSlot(slot);
        }
        if (cel == null) cel = tablica.getObjectiveForSlot(ScoreboardDisplaySlot.SIDEBAR);
        if (cel == null) {
            powiedz(client, "Nie ma tu żadnego scoreboardu.");
            return;
        }

        List<ScoreboardEntry> wpisy = tablica.getScoreboardEntries(cel).stream()
                .filter(w -> !w.hidden())
                .sorted(Comparator.comparingInt(ScoreboardEntry::value).reversed()
                        .thenComparing(ScoreboardEntry::owner, String.CASE_INSENSITIVE_ORDER))
                .limit(15)
                .toList();

        var ops = client.world.getRegistryManager().getOps(JsonOps.INSTANCE);
        JsonElement tytul = TextCodecs.CODEC.encodeStart(ops, cel.getDisplayName()).getOrThrow();

        JsonObject json = new JsonObject();
        json.add("tytul", tytul);
        JsonArray linie = new JsonArray();

        StringBuilder komendy = new StringBuilder();
        komendy.append("scoreboard objectives add kopia dummy ").append(tytul).append('\n');
        komendy.append("scoreboard objectives modify kopia numberformat blank\n");

        for (int i = 0; i < wpisy.size(); i++) {
            ScoreboardEntry wpis = wpisy.get(i);
            Text tekst = Team.decorateName(tablica.getScoreHolderTeam(wpis.owner()), wpis.name());
            JsonElement tekstJson = TextCodecs.CODEC.encodeStart(ops, tekst).getOrThrow();

            JsonObject linia = new JsonObject();
            linia.addProperty("zwykly_tekst", tekst.getString());
            linia.add("tekst", tekstJson);
            linia.addProperty("wynik", wpis.value());
            linie.add(linia);

            komendy.append("scoreboard players set linia").append(i).append(" kopia ")
                    .append(wpisy.size() - i).append('\n');
            komendy.append("scoreboard players display name linia").append(i).append(" kopia ")
                    .append(tekstJson).append('\n');
        }
        json.add("linie", linie);
        komendy.append("scoreboard objectives setdisplay sidebar kopia\n");

        try {
            Path folder = FabricLoader.getInstance().getGameDir().resolve("scoreboardy");
            Files.createDirectories(folder);
            String nazwa = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
            Files.writeString(folder.resolve(nazwa + ".json"),
                    new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(json));
            Files.writeString(folder.resolve(nazwa + ".mcfunction"), komendy.toString());
            powiedz(client, "Zapisano: scoreboardy/" + nazwa);
        } catch (IOException e) {
            powiedz(client, "Błąd zapisu: " + e.getMessage());
        }
    }

    private void powiedz(MinecraftClient client, String tekst) {
        client.player.sendMessage(Text.literal("[Kopiarka] " + tekst), false);
    }
}
