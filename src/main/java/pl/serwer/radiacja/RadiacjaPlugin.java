package pl.serwer.radiacja;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarFlag;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public class RadiacjaPlugin extends JavaPlugin implements Listener, CommandExecutor {

    private final Map<UUID, Double> radiacjaGracza = new HashMap<>();
    private final Map<UUID, Integer> czasJoduGracza = new HashMap<>();
    private final Map<UUID, Integer> czasGrzybkaGracza = new HashMap<>();
    private final Map<UUID, BossBar> paskiGraczy = new HashMap<>();

    private NamespacedKey kluczJodu;
    private NamespacedKey kluczGrzybka;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        kluczJodu = new NamespacedKey(this, "plyn_lugola");
        kluczGrzybka = new NamespacedKey(this, "grzybek_ochrona");

        Bukkit.getPluginManager().registerEvents(this, this);

        Objects.requireNonNull(getCommand("strefa")).setExecutor(this);
        Objects.requireNonNull(getCommand("strefazchologramem")).setExecutor(this);
        Objects.requireNonNull(getCommand("jod")).setExecutor(this);
        Objects.requireNonNull(getCommand("grzybek")).setExecutor(this);
        Objects.requireNonNull(getCommand("usungrzybek")).setExecutor(this);

        if (getConfig().getBoolean("jod.crafting-wlaczony", true)) {
            zarejestrujReceptureJodu();
        }

        // Co 1 sekundę (20 ticków): aktualizacja radiacji i BossBara
        Bukkit.getScheduler().runTaskTimer(this, this::aktualizujRadiacje, 20L, 20L);

        // Co 0.25 sekundy (5 ticków): wyświetlanie przenikalnego hologramu granicy, jeśli aktywny
        Bukkit.getScheduler().runTaskTimer(this, this::renderujHologramGranicy, 10L, 5L);

        getLogger().info("StrefaRadioaktywna uruchomiona!");
    }

    @Override
    public void onDisable() {
        for (BossBar bar : paskiGraczy.values()) {
            bar.removeAll();
        }
        paskiGraczy.clear();
    }

    private void zarejestrujReceptureJodu() {
        ItemStack wynik = stworzPlynLugola(1);
        ShapedRecipe receptura = new ShapedRecipe(kluczJodu, wynik);
        receptura.shape(" K ", "KMK", " K ");
        receptura.setIngredient('K', Material.KELP);
        receptura.setIngredient('M', Material.GOLDEN_CARROT);
        Bukkit.addRecipe(receptura);
    }

    public ItemStack stworzPlynLugola(int ilosc) {
        ItemStack item = new ItemStack(Material.POTION, ilosc);
        PotionMeta meta = (PotionMeta) item.getItemMeta();
        if (meta != null) {
            meta.setBasePotionType(PotionType.WATER);
            meta.setDisplayName(ChatColor.GREEN + "" + ChatColor.BOLD + "Płyn Lugola");
            int czas = getConfig().getInt("jod.czas-ochrony-sekundy", 60);
            meta.setLore(Arrays.asList(
                    ChatColor.GRAY + "Chroni przed promieniowaniem",
                    ChatColor.GRAY + "przez " + czas + " sekund."
            ));
            meta.setColor(Color.fromRGB(160, 82, 45));
            meta.addItemFlags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            meta.getPersistentDataContainer().set(kluczJodu, PersistentDataType.BYTE, (byte) 1);
            item.setItemMeta(meta);
        }
        return item;
    }

    public ItemStack stworzGrzybek(int ilosc) {
        ItemStack item = new ItemStack(Material.BROWN_MUSHROOM, ilosc);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "Grzybek");
            meta.setLore(Arrays.asList(
                    ChatColor.GRAY + "Kliknij prawym przyciskiem, aby zjeść.",
                    ChatColor.YELLOW + "Anuluje promieniowanie na 5 minut."
            ));
            meta.getPersistentDataContainer().set(kluczGrzybka, PersistentDataType.BYTE, (byte) 1);
            item.setItemMeta(meta);
        }
        return item;
    }

    @EventHandler
    public void onWypicieJodu(PlayerItemConsumeEvent event) {
        ItemStack item = event.getItem();
        if (item.getType() != Material.POTION || !item.hasItemMeta()) return;
        if (!item.getItemMeta().getPersistentDataContainer().has(kluczJodu, PersistentDataType.BYTE)) return;

        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        int czas = getConfig().getInt("jod.czas-ochrony-sekundy", 60);
        double spadek = getConfig().getDouble("jod.obnizenie-radiacji", 25.0);

        czasJoduGracza.put(uuid, czas);
        double nowaRad = Math.max(0.0, radiacjaGracza.getOrDefault(uuid, 0.0) - spadek);
        radiacjaGracza.put(uuid, nowaRad);

        player.sendMessage(ChatColor.DARK_GREEN + "Wypiłeś Płyn Lugola! Ochrona aktywna przez " + czas + "s.");
    }

    @EventHandler
    public void onZjedzenieGrzybka(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        ItemStack item = event.getItem();
        if (item == null || item.getType() != Material.BROWN_MUSHROOM || !item.hasItemMeta()) return;
        if (!item.getItemMeta().getPersistentDataContainer().has(kluczGrzybka, PersistentDataType.BYTE)) return;

        event.setCancelled(true);
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        item.setAmount(item.getAmount() - 1);
        czasGrzybkaGracza.put(uuid, 300);
        radiacjaGracza.put(uuid, 0.0);

        player.removePotionEffect(PotionEffectType.NAUSEA);
        player.removePotionEffect(PotionEffectType.POISON);
        player.playSound(player.getLocation(), Sound.ENTITY_GENERIC_EAT, 1.0f, 1.0f);
        player.sendMessage(ChatColor.GOLD + "Zjadłeś Grzybka! Promieniowanie anulowane na 5 minut.");
    }

    @EventHandler
    public void onWyjscie(PlayerQuitEvent event) {
        usunPasek(event.getPlayer().getUniqueId());
    }

    private void aktualizujRadiacje() {
        String nazwaSwiata = getConfig().getString("strefa.swiat", "world");
        double srodekX = getConfig().getDouble("strefa.srodek-x", 0.0);
        double srodekZ = getConfig().getDouble("strefa.srodek-z", 0.0);
        double promienBezpieczny = getConfig().getDouble("strefa.promien-bezpieczny", 2500.0);
        double przyrost = getConfig().getDouble("strefa.przyrost-na-sekunde", 30.0);
        double spadek = getConfig().getDouble("strefa.spadek-na-sekunde", 3.0);

        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID uuid = player.getUniqueId();

            int czasGrzybka = czasGrzybkaGracza.getOrDefault(uuid, 0);
            if (czasGrzybka > 0) {
                czasGrzybka--;
                czasGrzybkaGracza.put(uuid, czasGrzybka);
                radiacjaGracza.put(uuid, 0.0);
            }

            int czasJodu = czasJoduGracza.getOrDefault(uuid, 0);
            if (czasJodu > 0) {
                czasJodu--;
                czasJoduGracza.put(uuid, czasJodu);
            }

            if (!player.getWorld().getName().equalsIgnoreCase(nazwaSwiata)) {
                usunPasek(uuid);
                continue;
            }

            Location loc = player.getLocation();
            double dx = Math.abs(loc.getX() - srodekX);
            double dz = Math.abs(loc.getZ() - srodekZ);

            // Strefa kwadratowa wokół środka (srodekX, srodekZ)
            double dystansKwadrat = Math.max(dx, dz);
            boolean wStrefie = dystansKwadrat > promienBezpieczny;

            double rad = radiacjaGracza.getOrDefault(uuid, 0.0);

            if (wStrefie) {
                if (czasGrzybka > 0) {
                    rad = 0.0;
                } else if (czasJodu > 0) {
                    rad = Math.min(100.0, rad + (przyrost * 0.25));
                } else {
                    rad = Math.min(100.0, rad + przyrost);
                }

                radiacjaGracza.put(uuid, rad);

                // BossBar widoczny TYLKO wewnątrz strefy, niezależnie od trybu gry
                aktualizujPasek(player, rad, Math.round(dystansKwadrat), czasJodu, czasGrzybka);

                if (czasGrzybka <= 0) {
                    if (rad >= 40.0) {
                        player.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 60, 0, true, false));
                    }
                    if (rad >= 70.0) {
                        player.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 60, 0, true, false));
                    }
                    if (rad >= 100.0) {
                        player.damage(4.0);
                    }
                }
            } else {
                // Poza strefą: radiacja spada w tle, a BossBar jest ukryty
                rad = Math.max(0.0, rad - spadek);
                radiacjaGracza.put(uuid, rad);
                usunPasek(uuid);
            }
        }
    }

    private void renderujHologramGranicy() {
        if (!getConfig().getBoolean("strefa.hologram-aktywny", false)) return;

        String nazwaSwiata = getConfig().getString("strefa.swiat", "world");
        World world = Bukkit.getWorld(nazwaSwiata);
        if (world == null) return;

        double srodekX = getConfig().getDouble("strefa.srodek-x", 0.0);
        double srodekZ = getConfig().getDouble("strefa.srodek-z", 0.0);
        double r = getConfig().getDouble("strefa.promien-bezpieczny", 2500.0);

        double minX = srodekX - r;
        double maxX = srodekX + r;
        double minZ = srodekZ - r;
        double maxZ = srodekZ + r;

        Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(120, 255, 40), 1.6f);
        double zasiegWidzenia = 48.0;

        for (Player player : world.getPlayers()) {
            Location pLoc = player.getLocation();
            double px = pLoc.getX();
            double py = pLoc.getY();
            double pz = pLoc.getZ();

            // Renderuj krawędzie kwadratu znajdujące się w zasięgu gracza (w pełni przenikalne cząsteczki)
            // Ściany Z = minZ oraz Z = maxZ (wzdłuż osi X)
            for (double wallZ : new double[]{minZ, maxZ}) {
                if (Math.abs(pz - wallZ) <= zasiegWidzenia) {
                    double startX = Math.max(minX, Math.floor(px - zasiegWidzenia));
                    double endX = Math.min(maxX, Math.ceil(px + zasiegWidzenia));
                    for (double x = startX; x <= endX; x += 1.5) {
                        for (double dy = 0.2; dy <= 3.8; dy += 1.2) {
                            player.spawnParticle(Particle.DUST, x, py + dy, wallZ, 1, 0, 0, 0, 0, dust);
                        }
                    }
                }
            }

            // Ściany X = minX oraz X = maxX (wzdłuż osi Z)
            for (double wallX : new double[]{minX, maxX}) {
                if (Math.abs(px - wallX) <= zasiegWidzenia) {
                    double startZ = Math.max(minZ, Math.floor(pz - zasiegWidzenia));
                    double endZ = Math.min(maxZ, Math.ceil(pz + zasiegWidzenia));
                    for (double z = startZ; z <= endZ; z += 1.5) {
                        for (double dy = 0.2; dy <= 3.8; dy += 1.2) {
                            player.spawnParticle(Particle.DUST, wallX, py + dy, z, 1, 0, 0, 0, 0, dust);
                        }
                    }
                }
            }
        }
    }

    private void aktualizujPasek(Player player, double rad, long dystans, int czasJodu, int czasGrzybka) {
        UUID uuid = player.getUniqueId();
        BossBar bar = paskiGraczy.computeIfAbsent(uuid, k -> {
            BossBar nowy = Bukkit.createBossBar("", BarColor.RED, BarStyle.SEGMENTED_10, new BarFlag[0]);
            nowy.addPlayer(player);
            return nowy;
        });

        String tytul;
        if (czasGrzybka > 0) {
            bar.setColor(BarColor.YELLOW);
            String czasStr = String.format("%d:%02d", czasGrzybka / 60, czasGrzybka % 60);
            tytul = ChatColor.RED + "STREFA RADIOAKTYWNA " + ChatColor.GRAY + "| "
                    + ChatColor.GOLD + "Grzybek: " + czasStr + ChatColor.GRAY + " | "
                    + ChatColor.GREEN + "Radiacja: 0%" + ChatColor.GRAY + " | Dystans: " + dystans + "m";
        } else if (czasJodu > 0) {
            bar.setColor(BarColor.GREEN);
            tytul = ChatColor.RED + "STREFA RADIOAKTYWNA " + ChatColor.GRAY + "| "
                    + ChatColor.GREEN + "Jod: " + czasJodu + "s" + ChatColor.GRAY + " | "
                    + ChatColor.YELLOW + "Radiacja: " + Math.round(rad) + "%";
        } else {
            bar.setColor(rad >= 70.0 ? BarColor.PURPLE : BarColor.RED);
            tytul = ChatColor.RED + "" + ChatColor.BOLD + "STREFA RADIOAKTYWNA: "
                    + Math.round(rad) + "%" + ChatColor.GRAY + " | Dystans: " + dystans + "m";
        }

        bar.setTitle(tytul);
        bar.setProgress(Math.max(0.0, Math.min(1.0, rad / 100.0)));
    }

    private void usunPasek(UUID uuid) {
        BossBar bar = paskiGraczy.remove(uuid);
        if (bar != null) {
            bar.removeAll();
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("usungrzybek")) {
            if (!sender.isOp()) {
                sender.sendMessage(ChatColor.RED + "Tylko gracz z OP może użyć tej komendy.");
                return true;
            }
            if (args.length < 1) {
                sender.sendMessage(ChatColor.RED + "Podaj poprawnego gracza online.");
                return true;
            }
            Player cel = Bukkit.getPlayer(args[0]);
            if (cel == null) {
                sender.sendMessage(ChatColor.RED + "Podaj poprawnego gracza online.");
                return true;
            }
            czasGrzybkaGracza.remove(cel.getUniqueId());
            sender.sendMessage(ChatColor.GREEN + "Usunięto efekt Grzybka graczowi " + cel.getName() + ".");
            cel.sendMessage(ChatColor.YELLOW + "Efekt Grzybka został usunięty.");
            return true;
        }

        if (command.getName().equalsIgnoreCase("grzybek")) {
            if (!sender.isOp()) {
                sender.sendMessage(ChatColor.RED + "Tylko gracz z OP może użyć tej komendy.");
                return true;
            }
            if (args.length < 1) {
                sender.sendMessage(ChatColor.YELLOW + "Użycie: /grzybek <nick gracza>");
                return true;
            }
            Player cel = Bukkit.getPlayer(args[0]);
            if (cel == null) {
                sender.sendMessage(ChatColor.RED + "Nie znaleziono gracza online o nicku " + args[0]);
                return true;
            }
            cel.getInventory().addItem(stworzGrzybek(1));
            sender.sendMessage(ChatColor.GREEN + "Nadano Grzybka graczowi " + cel.getName() + ".");
            cel.sendMessage(ChatColor.GOLD + "Otrzymałeś Grzybka! Kliknij prawym przyciskiem, aby zjeść.");
            return true;
        }

        if (command.getName().equalsIgnoreCase("jod")) {
            if (args.length < 1) {
                sender.sendMessage(ChatColor.RED + "Podaj poprawnego gracza online.");
                return true;
            }
            Player cel = Bukkit.getPlayer(args[0]);
            if (cel == null) {
                sender.sendMessage(ChatColor.RED + "Podaj poprawnego gracza online.");
                return true;
            }
            cel.getInventory().addItem(stworzPlynLugola(1));
            sender.sendMessage(ChatColor.GREEN + "Nadano Płyn Lugola graczowi " + cel.getName() + ".");
            return true;
        }

        if (command.getName().equalsIgnoreCase("strefazchologramem")) {
            if (args.length >= 1 && args[0].equalsIgnoreCase("usun")) {
                getConfig().set("strefa.hologram-aktywny", false);
                saveConfig();
                sender.sendMessage(ChatColor.YELLOW + "Wyłączono hologram granicy strefy (sama strefa nadal działa).");
                return true;
            }
            if (!(sender instanceof Player player)) {
                sender.sendMessage(ChatColor.RED + "Tej komendy może użyć tylko gracz w grze.");
                return true;
            }
            getConfig().set("strefa.swiat", player.getWorld().getName());
            getConfig().set("strefa.srodek-x", player.getLocation().getX());
            getConfig().set("strefa.srodek-z", player.getLocation().getZ());
            if (args.length >= 1) {
                try {
                    getConfig().set("strefa.promien-bezpieczny", Double.parseDouble(args[0]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(ChatColor.RED + "Podaj poprawną liczbę jako promień, np. /strefazchologramem 100");
                    return true;
                }
            }
            getConfig().set("strefa.hologram-aktywny", true);
            saveConfig();
            sender.sendMessage(ChatColor.GREEN + "Ustawiono strefę radioaktywną z widoczną, przenikalną granicą hologramową!");
            return true;
        }

        if (command.getName().equalsIgnoreCase("strefa")) {
            if (args.length == 0) {
                sender.sendMessage(ChatColor.YELLOW + "Użycie: /strefa ustaw [promien] | /strefa promien <liczba> | /strefa reload");
                return true;
            }
            if (args[0].equalsIgnoreCase("reload")) {
                reloadConfig();
                sender.sendMessage(ChatColor.GREEN + "Przeładowano konfigurację Strefy Radioaktywnej.");
                return true;
            }
            if (args[0].equalsIgnoreCase("ustaw") && sender instanceof Player player) {
                getConfig().set("strefa.swiat", player.getWorld().getName());
                getConfig().set("strefa.srodek-x", player.getLocation().getX());
                getConfig().set("strefa.srodek-z", player.getLocation().getZ());
                if (args.length >= 2) {
                    getConfig().set("strefa.promien-bezpieczny", Double.parseDouble(args[1]));
                }
                getConfig().set("strefa.hologram-aktywny", false);
                saveConfig();
                sender.sendMessage(ChatColor.GREEN + "Ustawiono nowy środek strefy!");
                return true;
            }
            if (args[0].equalsIgnoreCase("promien") && args.length >= 2) {
                double nowyPromien = Double.parseDouble(args[1]);
                getConfig().set("strefa.promien-bezpieczny", nowyPromien);
                saveConfig();
                sender.sendMessage(ChatColor.GREEN + "Ustawiono bezpieczny promień na " + nowyPromien + " kratek.");
                return true;
            }
            sender.sendMessage(ChatColor.YELLOW + "Użycie: /strefa ustaw [promien] | /strefa promien <liczba> | /strefa reload");
            return true;
        }

        return false;
    }
}
