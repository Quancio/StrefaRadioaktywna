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
import org.bukkit.event.player.PlayerRespawnEvent;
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

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public class RadiacjaPlugin extends JavaPlugin implements Listener, CommandExecutor {

    private static final String[] PULSE_FRAMES = {"☢", "✦", "☣", "✦"};

    private final Map<UUID, Double> radiacjaGracza = new HashMap<>();
    private final Map<UUID, Integer> czasJoduGracza = new HashMap<>();
    private final Map<UUID, Integer> czasGrzybkaGracza = new HashMap<>();
    private final Map<UUID, BossBar> paskiGraczy = new HashMap<>();

    private NamespacedKey kluczJodu;
    private NamespacedKey kluczGrzybka;
    private NamespacedKey kluczMaski;
    private NamespacedKey kluczKombinezonu;
    private int animTick = 0;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        kluczJodu = new NamespacedKey(this, "plyn_lugola");
        kluczGrzybka = new NamespacedKey(this, "grzybek_ochrona");
        kluczMaski = new NamespacedKey(this, "maska_przeciwgazowa");
        kluczKombinezonu = new NamespacedKey(this, "kombinezon_ochronny");

        Bukkit.getPluginManager().registerEvents(this, this);

        Objects.requireNonNull(getCommand("strefa")).setExecutor(this);
        Objects.requireNonNull(getCommand("strefazchologramem")).setExecutor(this);
        Objects.requireNonNull(getCommand("usunhologram")).setExecutor(this);
        Objects.requireNonNull(getCommand("ustawspawn")).setExecutor(this);
        Objects.requireNonNull(getCommand("PlynLugola")).setExecutor(this);
        Objects.requireNonNull(getCommand("usunPlynLugola")).setExecutor(this);
        Objects.requireNonNull(getCommand("grzybek")).setExecutor(this);
        Objects.requireNonNull(getCommand("usungrzybek")).setExecutor(this);
        Objects.requireNonNull(getCommand("maska")).setExecutor(this);
        Objects.requireNonNull(getCommand("kombinezon")).setExecutor(this);

        if (getConfig().getBoolean("jod.crafting-wlaczony", true)) {
            zarejestrujReceptureJodu();
        }

        Bukkit.getScheduler().runTaskTimer(this, this::aktualizujRadiacje, 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(this, this::animujSwiat, 10L, 5L);

        getLogger().info("StrefaRadioaktywna v1.3.6 uruchomiona!");
    }

    @Override
    public void onDisable() {
        for (BossBar bar : paskiGraczy.values()) {
            bar.removeAll();
        }
        paskiGraczy.clear();
    }

    private void ustawModelPrzedmiotu(ItemMeta meta, String sciezka) {
        try {
            NamespacedKey modelKey = new NamespacedKey("strefaradioaktywna", sciezka);
            Method setItemModel = meta.getClass().getMethod("setItemModel", NamespacedKey.class);
            setItemModel.invoke(meta, modelKey);
        } catch (ReflectiveOperationException ignored) {
        }
    }

    private void ustawWyposazenieModelu(ItemMeta meta, EquipmentSlot slot, String assetNamespace, String assetPath) {
        try {
            Method getEquippable = meta.getClass().getMethod("getEquippable");
            Object equippable = getEquippable.invoke(meta);
            if (equippable == null) {
                Method setEquippable = meta.getClass().getMethod("setEquippable", equippableReturnType(meta));
                Object built = buildEquippable(meta, slot, assetNamespace, assetPath);
                if (built != null) {
                    setEquippable.invoke(meta, built);
                }
                return;
            }
            NamespacedKey assetKey = new NamespacedKey(assetNamespace, assetPath);
            try {
                Method setAssetId = equippable.getClass().getMethod("setAssetId", NamespacedKey.class);
                setAssetId.invoke(equippable, assetKey);
            } catch (NoSuchMethodException ignored) {
                Method setModel = equippable.getClass().getMethod("setModel", NamespacedKey.class);
                setModel.invoke(equippable, assetKey);
            }
            try {
                Method setSlot = equippable.getClass().getMethod("setSlot", EquipmentSlot.class);
                setSlot.invoke(equippable, slot);
            } catch (NoSuchMethodException ignored) {
            }
            Method setEquippable = meta.getClass().getMethod("setEquippable", equippable.getClass());
            setEquippable.invoke(meta, equippable);
        } catch (ReflectiveOperationException ignored) {
        }
    }

    private Class<?> equippableReturnType(ItemMeta meta) {
        try {
            return meta.getClass().getMethod("getEquippable").getReturnType();
        } catch (NoSuchMethodException e) {
            return Object.class;
        }
    }

    private Object buildEquippable(ItemMeta meta, EquipmentSlot slot, String assetNamespace, String assetPath) {
        try {
            Class<?> eqClass = equippableReturnType(meta);
            Method builderMethod = eqClass.getMethod("builder", EquipmentSlot.class);
            Object builder = builderMethod.invoke(null, slot);
            NamespacedKey assetKey = new NamespacedKey(assetNamespace, assetPath);
            try {
                Method assetIdMethod = builder.getClass().getMethod("assetId", NamespacedKey.class);
                assetIdMethod.invoke(builder, assetKey);
            } catch (NoSuchMethodException ignored) {
                Method modelMethod = builder.getClass().getMethod("model", NamespacedKey.class);
                modelMethod.invoke(builder, assetKey);
            }
            Method buildMethod = builder.getClass().getMethod("build");
            return buildMethod.invoke(builder);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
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
            int czas = getConfig().getInt("jod.czas-ochrony-sekundy", 600);
            meta.setLore(Arrays.asList(
                    ChatColor.GRAY + "Anuluje promieniowanie",
                    ChatColor.GRAY + "przez " + ChatColor.WHITE + czas + "s" + ChatColor.GRAY + "."
            ));
            meta.setColor(Color.fromRGB(160, 82, 45));
            meta.addItemFlags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            ustawModelPrzedmiotu(meta, "plyn_lugola");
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
            ustawModelPrzedmiotu(meta, "grzybek");
            meta.getPersistentDataContainer().set(kluczGrzybka, PersistentDataType.BYTE, (byte) 1);
            item.setItemMeta(meta);
        }
        return item;
    }

    public ItemStack stworzMaske(int ilosc) {
        ItemStack item = new ItemStack(Material.CARVED_PUMPKIN, ilosc);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.DARK_GREEN + "" + ChatColor.BOLD + "Maska Przeciwgazowa");
            int red = (int) Math.round(getConfig().getDouble("wyposazenie.redukcja-maska", 0.50) * 100);
            meta.setLore(Arrays.asList(
                    ChatColor.GRAY + "Załóż na głowę, aby chronić drogi oddechowe.",
                    ChatColor.GREEN + "Zmniejsza przyrost radiacji o " + red + "%."
            ));
            ustawModelPrzedmiotu(meta, "maska_przeciwgazowa");
            ustawWyposazenieModelu(meta, EquipmentSlot.HEAD, "strefaradioaktywna", "kombinezon");
            meta.getPersistentDataContainer().set(kluczMaski, PersistentDataType.BYTE, (byte) 1);
            item.setItemMeta(meta);
        }
        return item;
    }

    public ItemStack stworzKombinezon(int ilosc) {
        ItemStack item = new ItemStack(Material.LEATHER_CHESTPLATE, ilosc);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.YELLOW + "" + ChatColor.BOLD + "Kombinezon Ochronny");
            int red = (int) Math.round(getConfig().getDouble("wyposazenie.redukcja-kombinezon", 0.70) * 100);
            meta.setLore(Arrays.asList(
                    ChatColor.GRAY + "Załóż na tułów, aby osłonić ciało przed skażeniem.",
                    ChatColor.GREEN + "Zmniejsza przyrost radiacji o " + red + "%."
            ));
            meta.addItemFlags(ItemFlag.HIDE_DYE);
            ustawModelPrzedmiotu(meta, "kombinezon_ochronny");
            ustawWyposazenieModelu(meta, EquipmentSlot.CHEST, "strefaradioaktywna", "kombinezon");
            meta.getPersistentDataContainer().set(kluczKombinezonu, PersistentDataType.BYTE, (byte) 1);
            item.setItemMeta(meta);
        }
        return item;
    }

    private double obliczMnoznikWyposazenia(Player player) {
        ItemStack helmet = player.getInventory().getHelmet();
        ItemStack chest = player.getInventory().getChestplate();

        boolean maMaske = helmet != null && helmet.hasItemMeta()
                && helmet.getItemMeta().getPersistentDataContainer().has(kluczMaski, PersistentDataType.BYTE);
        boolean maKombinezon = chest != null && chest.hasItemMeta()
                && chest.getItemMeta().getPersistentDataContainer().has(kluczKombinezonu, PersistentDataType.BYTE);

        double redukcja = 0.0;
        if (maMaske && maKombinezon) {
            redukcja = getConfig().getDouble("wyposazenie.redukcja-zestaw", 0.90);
        } else if (maKombinezon) {
            redukcja = getConfig().getDouble("wyposazenie.redukcja-kombinezon", 0.70);
        } else if (maMaske) {
            redukcja = getConfig().getDouble("wyposazenie.redukcja-maska", 0.50);
        }

        redukcja = Math.max(0.0, Math.min(0.99, redukcja));
        return 1.0 - redukcja;
    }

    @EventHandler
    public void onWypicieJodu(PlayerItemConsumeEvent event) {
        ItemStack item = event.getItem();
        if (item.getType() != Material.POTION || !item.hasItemMeta()) return;
        if (!item.getItemMeta().getPersistentDataContainer().has(kluczJodu, PersistentDataType.BYTE)) return;

        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        int czas = getConfig().getInt("jod.czas-ochrony-sekundy", 600);
        czasJoduGracza.put(uuid, czas);
        radiacjaGracza.put(uuid, 0.0);

        player.removePotionEffect(PotionEffectType.NAUSEA);
        player.removePotionEffect(PotionEffectType.POISON);
        player.playSound(player.getLocation(), Sound.ENTITY_GENERIC_DRINK, 1.0f, 1.1f);
        player.sendMessage(ChatColor.DARK_GREEN + "Wypiłeś Płyn Lugola! Promieniowanie anulowane przez " + czas + "s.");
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
    public void onOdrodzenie(PlayerRespawnEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        czasJoduGracza.remove(uuid);
        czasGrzybkaGracza.remove(uuid);
        radiacjaGracza.put(uuid, 0.0);

        if (!getConfig().getBoolean("spawn.wlaczony", false)) return;

        String swiatNazwa = getConfig().getString("spawn.swiat", "world");
        World world = Bukkit.getWorld(swiatNazwa);
        if (world == null) return;

        double x = getConfig().getDouble("spawn.x", 0.0);
        double y = getConfig().getDouble("spawn.y", 64.0);
        double z = getConfig().getDouble("spawn.z", 0.0);
        float yaw = (float) getConfig().getDouble("spawn.yaw", 0.0);
        float pitch = (float) getConfig().getDouble("spawn.pitch", 0.0);

        event.setRespawnLocation(new Location(world, x, y, z, yaw, pitch));
    }

    @EventHandler
    public void onWyjscie(PlayerQuitEvent event) {
        usunPasek(event.getPlayer().getUniqueId());
    }

    private void aktualizujRadiacje() {
        animTick++;

        String nazwaSwiata = getConfig().getString("strefa.swiat", "world");
        double srodekX = getConfig().getDouble("strefa.srodek-x", 0.0);
        double srodekZ = getConfig().getDouble("strefa.srodek-z", 0.0);
        double promienBezpieczny = getConfig().getDouble("strefa.promien-bezpieczny", 2500.0);
        double przyrost = getConfig().getDouble("strefa.przyrost-na-sekunde", 30.0);
        double spadek = getConfig().getDouble("strefa.spadek-na-sekunde", 4.0);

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
                radiacjaGracza.put(uuid, 0.0);
            }

            if (!player.getWorld().getName().equalsIgnoreCase(nazwaSwiata)) {
                usunPasek(uuid);
                continue;
            }

            Location loc = player.getLocation();
            double dx = Math.abs(loc.getX() - srodekX);
            double dz = Math.abs(loc.getZ() - srodekZ);

            double dystansKwadrat = Math.max(dx, dz);
            boolean wStrefie = dystansKwadrat > promienBezpieczny;

            double rad = radiacjaGracza.getOrDefault(uuid, 0.0);

            if (wStrefie) {
                boolean maAnulowanie = czasGrzybka > 0 || czasJodu > 0;
                if (maAnulowanie) {
                    rad = 0.0;
                } else {
                    double mnoznik = obliczMnoznikWyposazenia(player);
                    rad = Math.min(100.0, rad + (przyrost * mnoznik));
                }

                radiacjaGracza.put(uuid, rad);
                aktualizujPasek(player, rad, Math.round(dystansKwadrat), czasJodu, czasGrzybka);

                if (!maAnulowanie) {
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
                rad = Math.max(0.0, rad - spadek);
                radiacjaGracza.put(uuid, rad);
                usunPasek(uuid);
            }
        }
    }

    private void animujSwiat() {
        String nazwaSwiata = getConfig().getString("strefa.swiat", "world");
        World world = Bukkit.getWorld(nazwaSwiata);
        if (world == null) return;

        double srodekX = getConfig().getDouble("strefa.srodek-x", 0.0);
        double srodekZ = getConfig().getDouble("strefa.srodek-z", 0.0);
        double r = getConfig().getDouble("strefa.promien-bezpieczny", 2500.0);

        boolean hologram = getConfig().getBoolean("strefa.hologram-aktywny", false);
        boolean czasteczkiStrefy = getConfig().getBoolean("strefa.czasteczki-w-strefie", true);

        double minX = srodekX - r;
        double maxX = srodekX + r;
        double minZ = srodekZ - r;
        double maxZ = srodekZ + r;

        double waveOffset = Math.sin(animTick * 0.4) * 0.5;
        Particle.DustOptions hologramDust = new Particle.DustOptions(Color.fromRGB(110, 255, 50), 1.8f);
        Particle.DustOptions radDust = new Particle.DustOptions(Color.fromRGB(220, 60, 30), 1.2f);
        double zasiegWidzenia = 48.0;

        for (Player player : world.getPlayers()) {
            Location pLoc = player.getLocation();
            double px = pLoc.getX();
            double py = pLoc.getY();
            double pz = pLoc.getZ();

            if (hologram) {
                for (double wallZ : new double[]{minZ, maxZ}) {
                    if (Math.abs(pz - wallZ) <= zasiegWidzenia) {
                        double startX = Math.max(minX, Math.floor(px - zasiegWidzenia));
                        double endX = Math.min(maxX, Math.ceil(px + zasiegWidzenia));
                        for (double x = startX; x <= endX; x += 1.5) {
                            player.spawnParticle(Particle.DUST, x, py + 0.4 + waveOffset, wallZ, 1, 0, 0, 0, 0, hologramDust);
                            player.spawnParticle(Particle.DUST, x, py + 2.4 - waveOffset, wallZ, 1, 0, 0, 0, 0, hologramDust);
                            player.spawnParticle(Particle.END_ROD, x, py + 1.4, wallZ, 1, 0, 0.1, 0, 0.01);
                        }
                    }
                }

                for (double wallX : new double[]{minX, maxX}) {
                    if (Math.abs(px - wallX) <= zasiegWidzenia) {
                        double startZ = Math.max(minZ, Math.floor(pz - zasiegWidzenia));
                        double endZ = Math.min(maxZ, Math.ceil(pz + zasiegWidzenia));
                        for (double z = startZ; z <= endZ; z += 1.5) {
                            player.spawnParticle(Particle.DUST, wallX, py + 0.4 + waveOffset, z, 1, 0, 0, 0, 0, hologramDust);
                            player.spawnParticle(Particle.DUST, wallX, py + 2.4 - waveOffset, z, 1, 0, 0, 0, 0, hologramDust);
                            player.spawnParticle(Particle.END_ROD, wallX, py + 1.4, z, 1, 0, 0.1, 0, 0.01);
                        }
                    }
                }
            }

            if (czasteczkiStrefy && Math.max(Math.abs(px - srodekX), Math.abs(pz - srodekZ)) > r) {
                player.spawnParticle(Particle.DUST, px, py + 1.0, pz, 4, 1.8, 0.9, 1.8, 0.01, radDust);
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

        String ikona = PULSE_FRAMES[Math.floorMod(animTick, PULSE_FRAMES.length)];
        String tytul;

        if (czasGrzybka > 0) {
            bar.setColor(BarColor.YELLOW);
            bar.setStyle(BarStyle.SEGMENTED_10);
            String czasStr = String.format("%d:%02d", czasGrzybka / 60, czasGrzybka % 60);
            tytul = ChatColor.GOLD + ikona + " STREFA RADIOAKTYWNA " + ChatColor.GRAY + "| "
                    + ChatColor.YELLOW + "Grzybek: " + czasStr + ChatColor.GRAY + " | "
                    + ChatColor.GREEN + "Radiacja: 0%" + ChatColor.GRAY + " | " + dystans + "m";
        } else if (czasJodu > 0) {
            bar.setColor(BarColor.GREEN);
            bar.setStyle(BarStyle.SEGMENTED_10);
            String czasStr = String.format("%d:%02d", czasJodu / 60, czasJodu % 60);
            tytul = ChatColor.GREEN + ikona + " STREFA RADIOAKTYWNA " + ChatColor.GRAY + "| "
                    + ChatColor.GREEN + "Płyn Lugola: " + czasStr + ChatColor.GRAY + " | "
                    + ChatColor.GREEN + "Radiacja: 0%" + ChatColor.GRAY + " | " + dystans + "m";
        } else {
            boolean krytycznie = rad >= 70.0;
            bar.setColor(krytycznie ? BarColor.PURPLE : BarColor.RED);
            bar.setStyle(krytycznie ? BarStyle.SEGMENTED_20 : BarStyle.SEGMENTED_10);
            tytul = (krytycznie ? ChatColor.DARK_PURPLE : ChatColor.RED) + "" + ChatColor.BOLD
                    + ikona + " STREFA RADIOAKTYWNA: " + Math.round(rad) + "%"
                    + ChatColor.GRAY + " | Dystans: " + dystans + "m";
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

    private void ustawWspolnySpawn(Player player, CommandSender sender) {
        Location loc = player.getLocation();
        getConfig().set("spawn.wlaczony", true);
        getConfig().set("spawn.swiat", loc.getWorld().getName());
        getConfig().set("spawn.x", loc.getX());
        getConfig().set("spawn.y", loc.getY());
        getConfig().set("spawn.z", loc.getZ());
        getConfig().set("spawn.yaw", loc.getYaw());
        getConfig().set("spawn.pitch", loc.getPitch());
        saveConfig();
        sender.sendMessage(ChatColor.GREEN + "Ustawiono wspólny spawn po śmierci dla wszystkich graczy!");
    }

    private void wyslijPomoc(CommandSender sender) {
        sender.sendMessage(ChatColor.DARK_GREEN + "=== " + ChatColor.GREEN + "" + ChatColor.BOLD
                + "StrefaRadioaktywna — Pomoc" + ChatColor.DARK_GREEN + " ===");
        sender.sendMessage(ChatColor.YELLOW + "/strefa help " + ChatColor.GRAY + "- lista wszystkich komend");
        sender.sendMessage(ChatColor.YELLOW + "/strefa ustaw [promien] " + ChatColor.GRAY + "- ustawia środek kwadratowej strefy");
        sender.sendMessage(ChatColor.YELLOW + "/strefa promien <liczba> " + ChatColor.GRAY + "- ustawia bezpieczny promień kwadratu");
        sender.sendMessage(ChatColor.YELLOW + "/strefa reload " + ChatColor.GRAY + "- przeładowuje config.yml");
        sender.sendMessage(ChatColor.YELLOW + "/strefazchologramem [promien] " + ChatColor.GRAY + "- tworzy strefę z przenikalnym hologramem");
        sender.sendMessage(ChatColor.YELLOW + "/usunhologram " + ChatColor.GRAY + "- usuwa strefę hologramową");
        sender.sendMessage(ChatColor.YELLOW + "/ustawspawn " + ChatColor.GRAY + "- ustawia spawn po śmierci dla każdego gracza");
        sender.sendMessage(ChatColor.YELLOW + "/PlynLugola [nick] " + ChatColor.GRAY + "- daje Płyn Lugola (10 min ochrony jak Grzybek)");
        sender.sendMessage(ChatColor.YELLOW + "/usunPlynLugola <nick> " + ChatColor.GRAY + "- usuwa aktywny efekt Płynu Lugola");
        sender.sendMessage(ChatColor.YELLOW + "/grzybek <nick> " + ChatColor.GRAY + "- daje jadalny Grzybek");
        sender.sendMessage(ChatColor.YELLOW + "/usungrzybek <nick> " + ChatColor.GRAY + "- usuwa aktywny efekt Grzybka");
        sender.sendMessage(ChatColor.YELLOW + "/maska [nick] " + ChatColor.GRAY + "- daje Maskę Przeciwgazową");
        sender.sendMessage(ChatColor.YELLOW + "/kombinezon [nick] " + ChatColor.GRAY + "- daje Kombinezon Ochronny");
    }

    private Player pobierzCelLubNadawce(CommandSender sender, String[] args, String komenda) {
        if (args.length >= 1) {
            Player cel = Bukkit.getPlayer(args[0]);
            if (cel == null) {
                sender.sendMessage(ChatColor.RED + "Nie znaleziono gracza online o nicku " + args[0]);
            }
            return cel;
        }
        if (sender instanceof Player p) {
            return p;
        }
        sender.sendMessage(ChatColor.YELLOW + "Użycie: " + komenda + " <nick gracza>");
        return null;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("maska")) {
            if (!sender.isOp()) {
                sender.sendMessage(ChatColor.RED + "Tylko gracz z OP może użyć tej komendy.");
                return true;
            }
            Player cel = pobierzCelLubNadawce(sender, args, "/maska");
            if (cel == null) return true;
            cel.getInventory().addItem(stworzMaske(1));
            sender.sendMessage(ChatColor.GREEN + "Nadano Maskę Przeciwgazową graczowi " + cel.getName() + ".");
            cel.sendMessage(ChatColor.DARK_GREEN + "Otrzymałeś Maskę Przeciwgazową!");
            return true;
        }

        if (command.getName().equalsIgnoreCase("kombinezon")) {
            if (!sender.isOp()) {
                sender.sendMessage(ChatColor.RED + "Tylko gracz z OP może użyć tej komendy.");
                return true;
            }
            Player cel = pobierzCelLubNadawce(sender, args, "/kombinezon");
            if (cel == null) return true;
            cel.getInventory().addItem(stworzKombinezon(1));
            sender.sendMessage(ChatColor.GREEN + "Nadano Kombinezon Ochronny graczowi " + cel.getName() + ".");
            cel.sendMessage(ChatColor.YELLOW + "Otrzymałeś Kombinezon Ochronny!");
            return true;
        }

        if (command.getName().equalsIgnoreCase("ustawspawn")) {
            if (!sender.isOp()) {
                sender.sendMessage(ChatColor.RED + "Tylko gracz z OP może użyć tej komendy.");
                return true;
            }
            if (!(sender instanceof Player player)) {
                sender.sendMessage(ChatColor.RED + "Tej komendy może użyć tylko gracz w grze.");
                return true;
            }
            ustawWspolnySpawn(player, sender);
            return true;
        }

        if (command.getName().equalsIgnoreCase("usunhologram")) {
            if (!sender.isOp()) {
                sender.sendMessage(ChatColor.RED + "Tylko gracz z OP może użyć tej komendy.");
                return true;
            }
            getConfig().set("strefa.hologram-aktywny", false);
            saveConfig();
            sender.sendMessage(ChatColor.GREEN + "Usunięto strefę hologramową! Zwykła strefa radioaktywna działa dalej.");
            return true;
        }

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

        if (command.getName().equalsIgnoreCase("usunPlynLugola")) {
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
            czasJoduGracza.remove(cel.getUniqueId());
            sender.sendMessage(ChatColor.GREEN + "Usunięto efekt Płynu Lugola graczowi " + cel.getName() + ".");
            cel.sendMessage(ChatColor.YELLOW + "Efekt Płynu Lugola został usunięty.");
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

        if (command.getName().equalsIgnoreCase("PlynLugola") || command.getName().equalsIgnoreCase("jod")) {
            if (!sender.isOp()) {
                sender.sendMessage(ChatColor.RED + "Tylko gracz z OP może użyć tej komendy.");
                return true;
            }
            Player cel = pobierzCelLubNadawce(sender, args, "/PlynLugola");
            if (cel == null) return true;
            cel.getInventory().addItem(stworzPlynLugola(1));
            sender.sendMessage(ChatColor.GREEN + "Nadano Płyn Lugola graczowi " + cel.getName() + ".");
            cel.sendMessage(ChatColor.DARK_GREEN + "Otrzymałeś Płyn Lugola!");
            return true;
        }

        if (command.getName().equalsIgnoreCase("strefazchologramem")) {
            if (!sender.isOp()) {
                sender.sendMessage(ChatColor.RED + "Tylko gracz z OP może użyć tej komendy.");
                return true;
            }
            if (args.length >= 1 && args[0].equalsIgnoreCase("usun")) {
                getConfig().set("strefa.hologram-aktywny", false);
                saveConfig();
                sender.sendMessage(ChatColor.GREEN + "Usunięto strefę hologramową!");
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
            sender.sendMessage(ChatColor.GREEN + "Utworzono kwadratową strefę z przenikalnym hologramem! Aby ją usunąć, wpisz /usunhologram.");
            return true;
        }

        if (command.getName().equalsIgnoreCase("strefa")) {
            if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
                wyslijPomoc(sender);
                return true;
            }
            if (args[0].equalsIgnoreCase("reload")) {
                reloadConfig();
                sender.sendMessage(ChatColor.GREEN + "Przeładowano konfigurację Strefy Radioaktywnej.");
                return true;
            }
            if (args[0].equalsIgnoreCase("ustawspawn") && sender instanceof Player player) {
                ustawWspolnySpawn(player, sender);
                return true;
            }
            if (args[0].equalsIgnoreCase("ustaw") && sender instanceof Player player) {
                getConfig().set("strefa.swiat", player.getWorld().getName());
                getConfig().set("strefa.srodek-x", player.getLocation().getX());
                getConfig().set("strefa.srodek-z", player.getLocation().getZ());
                if (args.length >= 2) {
                    getConfig().set("strefa.promien-bezpieczny", Double.parseDouble(args[1]));
                }
                saveConfig();
                sender.sendMessage(ChatColor.GREEN + "Ustawiono nowy środek strefy kwadratowej!");
                return true;
            }
            if (args[0].equalsIgnoreCase("promien") && args.length >= 2) {
                double nowyPromien = Double.parseDouble(args[1]);
                getConfig().set("strefa.promien-bezpieczny", nowyPromien);
                saveConfig();
                sender.sendMessage(ChatColor.GREEN + "Ustawiono bezpieczny promień kwadratu na " + nowyPromien + " kratek.");
                return true;
            }
            wyslijPomoc(sender);
            return true;
        }

        return false;
    }
}
