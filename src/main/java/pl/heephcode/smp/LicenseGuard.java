/*
 * Copyright (c) 2026 HeephCode (Heeph_). All Rights Reserved.
 * Unauthorized copying, redistribution, or rebranding of this plugin is prohibited.
 */
package pl.heephcode.smp;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

/**
 * Ochrona praw autorskich (Copyright) oraz opcjonalna blokada serwera (Server-Lock).
 * Zapobiega podszywaniu się pod autora (rebranding plugin.yml) oraz uruchamianiu
 * skradzionego pliku .jar na nieautoryzowanych serwerach po włączeniu blokady.
 */
public class LicenseGuard {

    public static final String COPYRIGHT_OWNER = "Heeph_ (HeephCode)";
    public static final String COPYRIGHT_YEAR = "2026";
    public static final String OFFICIAL_PLUGIN_NAME = "HeephCodeSMP";

    private final HeephCodeSmpPlugin plugin;
    private String serverFingerprint = "UNKNOWN";

    public LicenseGuard(HeephCodeSmpPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Sprawdza integralność metadanych plugin.yml oraz opcjonalną blokadę serwera.
     * Zwraca false jeśli wykryto nieautoryzowaną modyfikację / skradzioną kopię.
     */
    public boolean verifyOnStartup() {
        this.serverFingerprint = computeServerFingerprint();

        // 1. Weryfikacja nienaruszalności nazwy i autora (ochrona przed rebrandingiem)
        String name = plugin.getName();
        List<String> authors = plugin.getPluginMeta().getAuthors();
        boolean authorOk = false;
        for (String a : authors) {
            if (a != null && (a.equalsIgnoreCase("Heeph_") || a.equalsIgnoreCase("HeephCode"))) {
                authorOk = true;
                break;
            }
        }
        if (!OFFICIAL_PLUGIN_NAME.equals(name) || !authorOk) {
            plugin.getLogger().severe("============================================================");
            plugin.getLogger().severe(" [COPYRIGHT VIOLATION] Wykryto nieautoryzowana modyfikacje!");
            plugin.getLogger().severe(" Oficjalny autor: " + COPYRIGHT_OWNER + " | All Rights Reserved");
            plugin.getLogger().severe(" Plugin zostaje zablokowany.");
            plugin.getLogger().severe("============================================================");
            return false;
        }

        // 2. Opcjonalna blokada na konkretny serwer (aktywowana przez /smpadmin license bind)
        boolean lockEnabled = plugin.getConfig().getBoolean("license.server-lock", false);
        String boundHash = plugin.getConfig().getString("license.bound-fingerprint", "");
        if (lockEnabled && boundHash != null && !boundHash.isBlank()) {
            if (!boundHash.equalsIgnoreCase(serverFingerprint)) {
                plugin.getLogger().severe("============================================================");
                plugin.getLogger().severe(" [HEEPHCODE LICENSE] Ten plik .jar jest przypisany do INNEGO serwera!");
                plugin.getLogger().severe(" Wlasciciel praw autorskich: " + COPYRIGHT_OWNER);
                plugin.getLogger().severe(" Kopiowanie i uruchamianie na cudzym serwerze jest ZABRONIONE.");
                plugin.getLogger().severe("============================================================");
                return false;
            }
        }

        // 3. Oficjalny baner Copyright w konsoli
        plugin.getLogger().info("============================================================");
        plugin.getLogger().info("  " + OFFICIAL_PLUGIN_NAME + " v" + plugin.getPluginMeta().getVersion());
        plugin.getLogger().info("  Copyright (c) " + COPYRIGHT_YEAR + " " + COPYRIGHT_OWNER + " — All Rights Reserved");
        plugin.getLogger().info("  Kopiowanie, sprzedaz i rozpowszechnianie bez zgody ZABRONIONE.");
        plugin.getLogger().info("  Server Lock: " + (lockEnabled ? "AKTYWNY (" + shortFp() + ")" : "Gotowy (/smpadmin license bind)"));
        plugin.getLogger().info("============================================================");
        return true;
    }

    public String getServerFingerprint() {
        return serverFingerprint;
    }

    public String shortFp() {
        return serverFingerprint.length() >= 12 ? serverFingerprint.substring(0, 12) : serverFingerprint;
    }

    public void bindToCurrentServer(CommandSender actor) {
        plugin.getConfig().set("license.server-lock", true);
        plugin.getConfig().set("license.bound-fingerprint", serverFingerprint);
        plugin.saveConfig();
        actor.sendMessage(Text.cc("&8» &#FFD32A&lCOPYRIGHT &8| &aZablokowano plugin wyłącznie dla TEGO serwera! &8(ID: &f" + shortFp() + "&8)"));
        actor.sendMessage(Text.cc("&8» &7Jeśli ktoś skopiuje plik .jar na inny serwer, plugin automatycznie się wyłączy."));
    }

    public void unbindServerLock(CommandSender actor) {
        plugin.getConfig().set("license.server-lock", false);
        plugin.getConfig().set("license.bound-fingerprint", "");
        plugin.saveConfig();
        actor.sendMessage(Text.cc("&8» &#FFD32A&lCOPYRIGHT &8| &eZdjęto blokadę Server-Lock (możesz przenieść plugin na nowy hosting)."));
    }

    public void sendCopyrightInfo(CommandSender sender) {
        boolean locked = plugin.getConfig().getBoolean("license.server-lock", false);
        sender.sendMessage(Text.cc("&8&m----------------------------------------"));
        sender.sendMessage(Text.cc("&#FFD32A&l✦ HeephCode SMP &fv" + plugin.getPluginMeta().getVersion()));
        sender.sendMessage(Text.cc("&7Autor i Właściciel: &#FFD32A" + COPYRIGHT_OWNER));
        sender.sendMessage(Text.cc("&7Licencja: &cAll Rights Reserved © " + COPYRIGHT_YEAR));
        sender.sendMessage(Text.cc("&7Kopiowanie i rozpowszechnianie bez zgody jest zabronione."));
        if (plugin.isAdmin(sender)) {
            sender.sendMessage(Text.cc("&7Server-Lock: " + (locked ? "&aAKTYWNY" : "&eWYŁĄCZONY")
                    + " &8| ID serwera: &f" + shortFp()));
            sender.sendMessage(Text.cc("&8Komendy: &e/smpadmin license bind &8| &e/smpadmin license unbind"));
        }
        sender.sendMessage(Text.cc("&8&m----------------------------------------"));
    }

    private String computeServerFingerprint() {
        try {
            String dirPath = new File(".").getCanonicalPath();
            String ip = Bukkit.getIp() == null ? "" : Bukkit.getIp();
            int port = Bukkit.getPort();
            String worldName = Bukkit.getWorlds().isEmpty() ? "world" : Bukkit.getWorlds().get(0).getUID().toString();
            String raw = "HEEPHCODE-SMP-2026|" + dirPath + "|" + ip + ":" + port + "|" + worldName;
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] dig = md.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : dig) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "HEEPH-DEFAULT-FP";
        }
    }
}
