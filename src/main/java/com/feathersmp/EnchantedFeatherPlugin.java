package com.feathersmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.BanList;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

public class EnchantedFeatherPlugin extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {

    private NamespacedKey featherKey;
    private NamespacedKey pendingResetKey;
    private final Map<UUID, Long> activePowers = new HashMap<>();
    private final Random random = new Random();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        featherKey = new NamespacedKey(this, "enchanted_feather");
        pendingResetKey = new NamespacedKey(this, "pending_heart_reset");
        Bukkit.getPluginManager().registerEvents(this, this);
        if (getCommand("feather") != null) {
            getCommand("feather").setExecutor(this);
            getCommand("feather").setTabCompleter(this);
        }
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (hasActivePower(player)) {
                    if (player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR && player.isOnGround()) {
                        player.setAllowFlight(true);
                    }
                } else if (activePowers.remove(player.getUniqueId()) != null) {
                    if (player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR) {
                        player.setAllowFlight(false);
                        player.setFlying(false);
                    }
                    player.sendMessage(Component.text("Your Enchanted Feather power has worn off.", NamedTextColor.GRAY));
                }
            }
        }, 10L, 10L);
    }

    public ItemStack createEnchantedFeather(int amount) {
        ItemStack item = new ItemStack(Material.FEATHER, amount);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("Enchanted Feather", NamedTextColor.AQUA, TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                    Component.text("Right-click to consume:", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                    Component.text("- +1 Permanent Heart", NamedTextColor.RED).decoration(TextDecoration.ITALIC, false),
                    Component.text("- Double Jump & No Fall Damage", NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false),
                    Component.text("- +1x Bonus Mace Damage", NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false),
                    Component.text("Cannot be stored in Ender Chests", NamedTextColor.DARK_RED).decoration(TextDecoration.ITALIC, false)
            ));
            meta.addEnchant(Enchantment.UNBREAKING, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            meta.getPersistentDataContainer().set(featherKey, PersistentDataType.BYTE, (byte) 1);
            item.setItemMeta(meta);
        }
        return item;
    }

    public boolean isEnchantedFeather(ItemStack item) {
        return item != null && item.getType() == Material.FEATHER && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(featherKey, PersistentDataType.BYTE);
    }

    public boolean hasActivePower(Player player) {
        Long expiry = activePowers.get(player.getUniqueId());
        return expiry != null && System.currentTimeMillis() < expiry;
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();
        if (!isEnchantedFeather(item)) return;
        event.setCancelled(true);

        AttributeInstance maxHealthAttr = player.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealthAttr != null) {
            double maxAllowed = getConfig().getDouble("max-hearts", 20.0) * 2.0;
            double currentMax = maxHealthAttr.getBaseValue();
            if (currentMax < maxAllowed) {
                double newMax = Math.min(maxAllowed, currentMax + 2.0);
                maxHealthAttr.setBaseValue(newMax);
                player.setHealth(Math.min(newMax, player.getHealth() + 2.0));
            }
        }
        item.setAmount(item.getAmount() - 1);
        int duration = getConfig().getInt("power-duration-seconds", 60);
        activePowers.put(player.getUniqueId(), System.currentTimeMillis() + (duration * 1000L));
        if (player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR) {
            player.setAllowFlight(true);
        }
        player.playSound(player.getLocation(), Sound.BLOCK_SLIME_BLOCK_PLACE, 1.0f, 1.2f);
        player.sendMessage(Component.text("Enchanted Feather consumed! +1 Heart & Sky Powers active for " + duration + "s!", NamedTextColor.AQUA));
    }

    @EventHandler
    public void onPlayerToggleFlight(PlayerToggleFlightEvent event) {
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR || !hasActivePower(player)) return;
        event.setCancelled(true);
        player.setAllowFlight(false);
        player.setFlying(false);
        Vector velocity = player.getLocation().getDirection()
                .multiply(getConfig().getDouble("double-jump-forward", 0.65))
                .setY(getConfig().getDouble("double-jump-upward", 1.15));
        player.setVelocity(velocity);
        player.getWorld().playSound(player.getLocation(), Sound.BLOCK_SLIME_BLOCK_FALL, 1.2f, 1.0f);
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR
                && hasActivePower(player) && player.isOnGround() && !player.getAllowFlight()) {
            player.setAllowFlight(true);
        }
    }

    @EventHandler
    public void onFallDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && event.getCause() == EntityDamageEvent.DamageCause.FALL && hasActivePower(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onMaceAttack(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player attacker && hasActivePower(attacker)
                && attacker.getInventory().getItemInMainHand().getType() == Material.MACE) {
            event.setDamage(event.getDamage() * (1.0 + getConfig().getDouble("mace-bonus-multiplier", 1.0)));
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getType() != InventoryType.ENDER_CHEST) return;
        if (isEnchantedFeather(event.getCurrentItem()) || isEnchantedFeather(event.getCursor())) {
            event.setCancelled(true);
            event.getWhoClicked().sendMessage(Component.text("You cannot put Enchanted Feathers in an Ender Chest!", NamedTextColor.RED));
            return;
        }
        if (event.getClick() == ClickType.NUMBER_KEY && isEnchantedFeather(event.getWhoClicked().getInventory().getItem(event.getHotbarButton()))) {
            event.setCancelled(true);
            event.getWhoClicked().sendMessage(Component.text("You cannot put Enchanted Feathers in an Ender Chest!", NamedTextColor.RED));
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getType() == InventoryType.ENDER_CHEST && isEnchantedFeather(event.getOldCursor())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onChickenDeath(EntityDeathEvent event) {
        if (event.getEntityType() == EntityType.CHICKEN && random.nextDouble() <= getConfig().getDouble("chicken-drop-chance", 0.02)) {
            event.getDrops().add(createEnchantedFeather(1));
        }
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer == null || killer.equals(victim)) return;

        event.getDrops().add(createEnchantedFeather(1));
        AttributeInstance maxHealthAttr = victim.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealthAttr == null) return;

        double newMaxHealth = maxHealthAttr.getBaseValue() - 2.0;
        if (newMaxHealth <= 0.0) {
            event.getDrops().clear();
            victim.getInventory().clear();
            victim.getPersistentDataContainer().set(pendingResetKey, PersistentDataType.BYTE, (byte) 1);
            maxHealthAttr.setBaseValue(20.0);
            String banMsg = getConfig().getString("ban-message", "Your feathers were plucke of");
            Bukkit.getScheduler().runTask(this, () -> {
                Bukkit.getBanList(BanList.Type.NAME).addBan(victim.getName(), banMsg, null, "EnchantedFeatherSMP");
                victim.kick(Component.text(banMsg, NamedTextColor.RED));
            });
        } else {
            maxHealthAttr.setBaseValue(newMaxHealth);
            victim.sendMessage(Component.text("You lost 1 heart! Remaining hearts: " + (int) (newMaxHealth / 2), NamedTextColor.RED));
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (player.getPersistentDataContainer().has(pendingResetKey, PersistentDataType.BYTE)) {
            player.getPersistentDataContainer().remove(pendingResetKey);
            player.getInventory().clear();
            AttributeInstance maxHealthAttr = player.getAttribute(Attribute.MAX_HEALTH);
            if (maxHealthAttr != null) maxHealthAttr.setBaseValue(20.0);
            player.setHealth(20.0);
            player.sendMessage(Component.text("You have been unbanned! Your hearts and inventory were reset.", NamedTextColor.GREEN));
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        activePowers.remove(event.getPlayer().getUniqueId());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String... args) {
        if (!sender.hasPermission("enchantedfeather.admin")) {
            sender.sendMessage(Component.text("You do not have permission to use this command.", NamedTextColor.RED));
            return true;
        }
        List<String> list = Arrays.asList(args);
        if (list.isEmpty()) {
            sender.sendMessage(Component.text("Usage: /feather [give|reload|un-ban]", NamedTextColor.YELLOW));
            return true;
        }
        switch (list.get(0).toLowerCase()) {
            case "give" -> {
                if (list.size() < 3) {
                    sender.sendMessage(Component.text("Usage: /feather give [player] [amount]", NamedTextColor.RED));
                    return true;
                }
                Player target = Bukkit.getPlayerExact(list.get(1));
                if (target == null) {
                    sender.sendMessage(Component.text("Player not found.", NamedTextColor.RED));
                    return true;
                }
                try {
                    int amount = Integer.parseInt(list.get(2));
                    if (amount <= 0) throw new NumberFormatException();
                    target.getInventory().addItem(createEnchantedFeather(amount));
                    sender.sendMessage(Component.text("Gave " + amount + " Enchanted Feather(s) to " + target.getName() + ".", NamedTextColor.GREEN));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Component.text("Amount must be a positive number.", NamedTextColor.RED));
                }
            }
            case "reload" -> {
                reloadConfig();
                sender.sendMessage(Component.text("EnchantedFeatherSMP config reloaded!", NamedTextColor.GREEN));
            }
            case "un-ban", "unban" -> {
                if (list.size() < 2) {
                    sender.sendMessage(Component.text("Usage: /feather un-ban [player]", NamedTextColor.RED));
                    return true;
                }
                String targetName = list.get(1);
                OfflinePlayer offlineTarget = Bukkit.getOfflinePlayer(targetName);
                if (Bukkit.getBanList(BanList.Type.NAME).isBanned(targetName)) {
                    Bukkit.getBanList(BanList.Type.NAME).pardon(targetName);
                }
                if (offlineTarget.getUniqueId() != null) {
                    File playerData = new File(Bukkit.getWorlds().get(0).getWorldFolder(), "playerdata/" + offlineTarget.getUniqueId() + ".dat");
                    if (playerData.exists()) playerData.delete();
                }
                sender.sendMessage(Component.text("Unbanned " + targetName + " and reset their hearts and inventory.", NamedTextColor.GREEN));
            }
            default -> sender.sendMessage(Component.text("Unknown subcommand. Use: give, reload, un-ban", NamedTextColor.RED));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String... args) {
        if (!sender.hasPermission("enchantedfeather.admin")) return List.of();
        List<String> list = Arrays.asList(args);
        if (list.size() == 1) return Arrays.asList("give", "reload", "un-ban");
        if (list.size() == 2 && list.get(0).equalsIgnoreCase("give")) {
            List<String> names = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) names.add(p.getName());
            return names;
        }
        return List.of();
    }
}
