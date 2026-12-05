package pl.serwer.radiacja;

import org.bukkit.*;
import org.bukkit.boss.BarColor;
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

import java.util.*;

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
        Objects.requireNonNull(getCommand("jod")).setExecutor(this);
        Objects.requireNonNull(getCommand("grzybek")).setExecutor(this);
        Objects.requireNonNull(getCommand("usungrzybek")).setExecutor(this);

        if (getConfig().getBoolean("jod.crafting-wlaczony", true)) {
            zarejestrujReceptureJodu();
        }

        Bukkit.getScheduler().runTaskTimer(this, this::aktualizujRadiacje, 20L, 20L);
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
        ItemStack jod = stworzPlynLugola(1);
        ShapedRecipe receptura = new ShapedRecipe(kluczJodu, jod);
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
            meta.setLore(Arrays.asList(
                    ChatColor.GRAY + "Chroni przed promieniowaniem",
                    ChatColor.GRAY + "przez " + getConfig().getInt("jod.czas-ochrony-sekundy", 60) + " sekund."
            ));
            meta.setColor(Color.fromRGB(46, 204, 113));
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

        if (item.getItemMeta().getPersistentDataContainer().has(kluczJodu, PersistentDataType.BYTE)) {
            Player p = event.getPlayer();
            UUID uuid = p.getUniqueId();
            int czas = getConfig().getInt("jod.czas-ochrony-sekundy", 60);
            double spadek = getConfig().getDouble("jod.obnizenie-radiacji", 25.0);

            czasJoduGracza.put(uuid, czas);
            double nowaRad = Math.max(0.0, radiacjaGracza.getOrDefault(uuid, 0.0) - spadek);
            radiacjaGracza.put(uuid, nowaRad);

            p.sendMessage(ChatColor.DARK_GREEN + "Wypiłeś Płyn Lugola! Ochrona aktywna przez " + czas + "s.");
        }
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

        Player p = event.getPlayer();
        UUID uuid = p.getUniqueId();

        item.setAmount(item.getAmount() - 1);
        czasGrzybkaGracza.put(uuid, 300);
        radiacjaGracza.put(uuid, 0.0);
        p.removePotionEffect(PotionEffectType.NAUSEA);
        p.removePotionEffect(PotionEffectType.POISON);
        p.playSound(p.getLocation(), Sound.ENTITY_GENERIC_EAT, 1.0f, 1.0f);
        p.sendMessage(ChatColor.GOLD + "Zjadłeś Grzybka! Promieniowanie anulowane na 5 minut.");
    }

    @EventHandler
    public void onWyjscie(PlayerQuitEvent event) {
        BossBar bar = paskiGraczy.remove(event.getPlayer().getUniqueId());
        if (bar != null) bar.removeAll();
    }

    private void aktualizujRadiacje() {
        String nazwaSwiata = getConfig().getString("strefa.swiat", "world");
        double sx = getConfig().getDouble("strefa.srodek-x", 0.0);
        double sz = getConfig().getDouble("strefa.srodek-z", 0.0);
        double promien = getConfig().getDouble("strefa.promien-bezpieczny", 2500.0);
        double przyrost = getConfig().getDouble("strefa.przyrost-na-sekunde", 2.0);
        double spadek = getConfig().getDouble("strefa.spadek-na-sekunde", 3.0);

        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID uuid = p.getUniqueId();
            if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) {
                usunPasek(uuid);
                continue;
            }

            int grzybek = czasGrzybkaGracza.getOrDefault(uuid, 0);
            if (grzybek > 0) {
                grzybek = grzybek - 1;
                czasGrzybkaGracza.put(uuid, grzybek);
                radiacjaGracza.put(uuid, 0.0);
            }

            int jod = czasJoduGracza.getOrDefault(uuid, 0);
            if (jod > 0) {
                czasJoduGracza.put(uuid, jod - 1);
            }

            boolean wStrefie = false;
            double dystans = 0.0;
            if (p.getWorld().getName().equalsIgnoreCase(nazwaSwiata)) {
                double dx = p.getLocation().getX() - sx;
                double dz = p.getLocation().getZ() - sz;
                dystans = Math.sqrt(dx * dx + dz * dz);
                if (dystans >= promien) {
                    wStrefie = true;
                }
            }

            double rad = radiacjaGracza.getOrDefault(uuid, 0.0);

            if (wStrefie) {
                if (grzybek > 0) {
                    rad = 0.0;
                    radiacjaGracza.put(uuid, 0.0);
                } else if (jod <= 0) {
                    rad = Math.min(100.0, rad + przyrost);
                    radiacjaGracza.put(uuid, rad);
                }

                aktualizujPasek(p, true, rad, jod, grzybek, (int) Math.round(dystans));

                if (grzybek <= 0) {
                    if (rad >= 40.0) {
                        p.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 60, 0, true, false));
                    }
                    if (rad >= 70.0) {
                        p.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 60, 0, true, false));
                    }
                    if (rad >= 100.0) {
                        p.damage(4.0);
                    }
                }
            } else if (grzybek > 0) {
                aktualizujPasek(p, false, 0.0, jod, grzybek, (int) Math.round(dystans));
            } else if (rad > 0.0) {
                rad = Math.max(0.0, rad - spadek);
                radiacjaGracza.put(uuid, rad);
                if (rad > 0.0) {
                    aktualizujPasek(p, false, rad, jod, 0, (int) Math.round(dystans));
                } else {
                    usunPasek(uuid);
                }
            } else {
                usunPasek(uuid);
            }
        }
    }

    private void aktualizujPasek(Player p, boolean wStrefie, double rad, int jod, int grzybek, int dystans) {
        UUID uuid = p.getUniqueId();
        BossBar bar = paskiGraczy.computeIfAbsent(uuid, k -> {
            BossBar b = Bukkit.createBossBar("", BarColor.RED, BarStyle.SEGMENTED_10);
            b.addPlayer(p);
            return b;
        });

        String grzybekInfo = "";
        if (grzybek > 0) {
            int min = grzybek / 60;
            int sek = grzybek % 60;
            grzybekInfo = " | " + ChatColor.GOLD + "Grzybek: " + String.format("%d:%02d", min, sek);
        }

        String tekst;
        if (wStrefie) {
            if (grzybek > 0) {
                bar.setColor(BarColor.YELLOW);
                tekst = ChatColor.RED + "STREFA RADIOAKTYWNA " + ChatColor.GRAY + "| " +
                        ChatColor.GREEN + "Radiacja: 0% " + ChatColor.GRAY + "| Dystans: " + dystans + "m" + grzybekInfo;
            } else if (jod > 0) {
                bar.setColor(BarColor.GREEN);
                tekst = ChatColor.RED + "STREFA RADIOAKTYWNA " + ChatColor.GRAY + "| " +
                        ChatColor.GREEN + "Jod: " + jod + "s " + ChatColor.GRAY + "| " +
                        ChatColor.YELLOW + "Radiacja: " + Math.round(rad) + "%";
            } else {
                bar.setColor(rad >= 70 ? BarColor.PURPLE : BarColor.RED);
                tekst = ChatColor.RED + "" + ChatColor.BOLD + "STREFA RADIOAKTYWNA: " + Math.round(rad) + "% " +
                        ChatColor.GRAY + "| Dystans: " + dystans + "m";
            }
        } else if (grzybek > 0) {
            bar.setColor(BarColor.YELLOW);
            tekst = ChatColor.GOLD + "Ochrona Grzybka: " +
                    String.format("%d:%02d", grzybek / 60, grzybek % 60) +
                    ChatColor.GRAY + " | " + ChatColor.GREEN + "Radiacja: 0%";
        } else if (jod > 0) {
            bar.setColor(BarColor.GREEN);
            tekst = ChatColor.GREEN + "Ochrona Jodu: " + jod + "s " + ChatColor.GRAY + "| " +
                    ChatColor.YELLOW + "Radiacja: " + Math.round(rad) + "%";
        } else {
            bar.setColor(rad >= 70 ? BarColor.PURPLE : BarColor.RED);
            tekst = ChatColor.RED + "PROMIENIOWANIE: " + Math.round(rad) + "%";
        }

        bar.setTitle(tekst);
        bar.setProgress(Math.max(0.0, Math.min(1.0, rad / 100.0)));
    }

    private void usunPasek(UUID uuid) {
        BossBar bar = paskiGraczy.remove(uuid);
        if (bar != null) bar.removeAll();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("usungrzybek")) {
            if (!sender.isOp()) {
                sender.sendMessage(ChatColor.RED + "Tylko gracz z OP może używać tej komendy.");
                return true;
            }
            Player cel = args.length > 0 ? Bukkit.getPlayer(args[0]) : (sender instanceof Player ? (Player) sender : null);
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
                sender.sendMessage(ChatColor.RED + "Tylko gracz z OP może używać tej komendy.");
                return true;
            }
            if (args.length == 0) {
                sender.sendMessage(ChatColor.YELLOW + "Użycie: /grzybek <nick gracza>");
                return true;
            }
            Player cel = Bukkit.getPlayer(args[0]);
            if (cel == null) {
                sender.sendMessage(ChatColor.RED + "Nie znaleziono gracza online o nicku " + args[0] + ".");
                return true;
            }
            cel.getInventory().addItem(stworzGrzybek(1));
            sender.sendMessage(ChatColor.GREEN + "Nadano Grzybka graczowi " + cel.getName() + ".");
            cel.sendMessage(ChatColor.GOLD + "Otrzymałeś Grzybka! Kliknij prawym przyciskiem, aby zjeść.");
            return true;
        }

        if (command.getName().equalsIgnoreCase("jod")) {
            Player cel = args.length > 0 ? Bukkit.getPlayer(args[0]) : (sender instanceof Player ? (Player) sender : null);
            if (cel == null) {
                sender.sendMessage(ChatColor.RED + "Podaj poprawnego gracza online.");
                return true;
            }
            cel.getInventory().addItem(stworzPlynLugola(1));
            sender.sendMessage(ChatColor.GREEN + "Nadano Płyn Lugola graczowi " + cel.getName());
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

            if (args[0].equalsIgnoreCase("ustaw") && sender instanceof Player p) {
                getConfig().set("strefa.swiat", p.getWorld().getName());
                getConfig().set("strefa.srodek-x", p.getLocation().getX());
                getConfig().set("strefa.srodek-z", p.getLocation().getZ());
                if (args.length > 1) {
                    getConfig().set("strefa.promien-bezpieczny", Double.parseDouble(args[1]));
                }
                saveConfig();
                sender.sendMessage(ChatColor.GREEN + "Ustawiono nowy środek strefy!");
                return true;
            }

            if (args[0].equalsIgnoreCase("promien") && args.length > 1) {
                getConfig().set("strefa.promien-bezpieczny", Double.parseDouble(args[1]));
                saveConfig();
                sender.sendMessage(ChatColor.GREEN + "Ustawiono bezpieczny promień na " + args[1] + " kratek.");
                return true;
            }
        }
        return true;
    }
}
