package me.combat;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

public class CombatPlugin extends JavaPlugin implements Listener {
    private static final long COMBAT_MS = 60_000;
    private final Map<UUID, Long> combat = new HashMap<>();

    @Override
    public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, this::tick, 20L, 20L);
    }

    private void tick() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, Long>> it = combat.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Long> e = it.next();
            Player p = Bukkit.getPlayer(e.getKey());
            long left = (e.getValue() - now + 999) / 1000;
            if (left <= 0) {
                it.remove();
                if (p != null) msg(p, "You are out of combat.", NamedTextColor.GREEN);
            } else if (p != null) {
                p.sendActionBar(Component.text("In combat: " + left + "s - don't log out!", NamedTextColor.RED));
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        // getCausingEntity also covers arrows, tridents and TNT
        if (!(event.getDamageSource().getCausingEntity() instanceof Player attacker)) return;
        if (attacker.equals(victim) || areFriends(attacker.getUniqueId(), victim.getUniqueId())) return;
        tag(attacker);
        tag(victim);
    }

    private void tag(Player p) {
        if (combat.put(p.getUniqueId(), System.currentTimeMillis() + COMBAT_MS) == null) {
            msg(p, "You are in combat for 60s. Logging out will kill you!", NamedTextColor.RED);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        Long until = combat.remove(p.getUniqueId());
        if (until == null || until <= System.currentTimeMillis()) return;
        // don't punish kicks or server restarts
        if (Bukkit.isStopping() || event.getReason() == PlayerQuitEvent.QuitReason.KICKED) return;
        p.setHealth(0);
        Bukkit.broadcast(Component.text(p.getName() + " logged out during combat!", NamedTextColor.RED));
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        combat.remove(event.getPlayer().getUniqueId());
    }

    // Friendship only counts when BOTH players added each other
    private boolean areFriends(UUID a, UUID b) {
        return friends(a).contains(b.toString()) && friends(b).contains(a.toString());
    }

    private List<String> friends(UUID id) {
        return getConfig().getStringList("friends." + id);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) return true;
        List<String> list = new ArrayList<>(friends(p.getUniqueId()));

        if (args.length == 1 && args[0].equalsIgnoreCase("list")) {
            List<String> names = new ArrayList<>();
            for (String id : list) {
                OfflinePlayer f = Bukkit.getOfflinePlayer(UUID.fromString(id));
                names.add(f.getName() + (areFriends(p.getUniqueId(), f.getUniqueId()) ? "" : " (pending)"));
            }
            msg(p, "Friends: " + (names.isEmpty() ? "none" : String.join(", ", names)), NamedTextColor.YELLOW);
            return true;
        }
        if (args.length != 2) return false;

        boolean add = args[0].equalsIgnoreCase("add");
        if (!add && !args[0].equalsIgnoreCase("remove")) return false;

        OfflinePlayer target = add ? Bukkit.getPlayerExact(args[1]) : Bukkit.getOfflinePlayerIfCached(args[1]);
        if (target == null || target.getUniqueId().equals(p.getUniqueId())) {
            msg(p, "Player not found (they must be online to add).", NamedTextColor.RED);
            return true;
        }
        if (combat.containsKey(p.getUniqueId())) {
            msg(p, "You can't change friends during combat.", NamedTextColor.RED);
            return true;
        }

        String id = target.getUniqueId().toString();
        list.remove(id);
        if (add) list.add(id);
        getConfig().set("friends." + p.getUniqueId(), list);
        saveConfig();

        if (!add) {
            msg(p, "Friend removed.", NamedTextColor.YELLOW);
        } else if (areFriends(p.getUniqueId(), target.getUniqueId())) {
            msg(p, "You are now friends with " + args[1] + ".", NamedTextColor.GREEN);
        } else {
            msg(p, "Request saved. " + args[1] + " must type /friend add " + p.getName(), NamedTextColor.YELLOW);
            if (target.getPlayer() != null) {
                msg(target.getPlayer(), p.getName() + " wants to be friends: /friend add " + p.getName(), NamedTextColor.YELLOW);
            }
        }
        return true;
    }

    private void msg(Player p, String text, NamedTextColor color) {
        p.sendMessage(Component.text(text, color));
    }
}
