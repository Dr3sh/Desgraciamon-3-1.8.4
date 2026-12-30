package net.desgraciamon.guilds;

import com.cobblemon.mod.common.api.Priority;
import com.cobblemon.mod.common.api.battles.model.actor.ActorType;
import com.cobblemon.mod.common.api.battles.model.actor.BattleActor;
import com.cobblemon.mod.common.api.events.Cancelable;
import com.cobblemon.mod.common.api.events.CobblemonEvents;
import com.cobblemon.mod.common.api.pokemon.experience.CandyExperienceSource;
import com.cobblemon.mod.common.api.reactive.CancelableObservable;
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor;
import com.cobblemon.mod.common.pokemon.Pokemon;
import java.lang.reflect.Field;
import java.math.BigInteger;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import kotlin.Unit;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class GuildSynergyManager {
   private static final double PROXIMITY_RADIUS_SQ = 1024.0;
   private static final long BATTLE_CONTEXT_TTL_MS = 5000L;
   private static final Map<UUID, Integer> debugBots = new ConcurrentHashMap<>();
   private static final Map<UUID, Integer> lastKnownCounts = new ConcurrentHashMap<>();
   private static final Map<UUID, BattleContext> lastBattleContext = new ConcurrentHashMap<>();
   private static int tickCounter = 0;

   private record BattleContext(boolean isNpc, long timestampMs) {
   }

   private GuildSynergyManager() {
   }

   public static void initialize() {
      try {
         CobblemonEvents.EXPERIENCE_GAINED_EVENT_PRE.subscribe(Priority.NORMAL, event -> {
            if (event.getSource() instanceof CandyExperienceSource) {
               return Unit.INSTANCE;
            }
            Pokemon pokemon = event.getPokemon();
            if (pokemon == null) {
               return Unit.INSTANCE;
            } else {
               ServerPlayer player = pokemon.getOwnerPlayer();
               if (player == null) {
                  return Unit.INSTANCE;
               } else {
                  int nearby = getNearbyCount(player);
                  int baseXp = event.getExperience();
                  if (nearby >= 1 && baseXp > 0) {
                     float multiplier = getXpMultiplier(nearby);
                     int boosted = Math.max(baseXp + 1, Math.round((float)baseXp * multiplier));
                     event.setExperience(boosted);
                  }

                  return Unit.INSTANCE;
               }
            }
         });
         CobblemonEvents.BATTLE_VICTORY.subscribe(Priority.HIGHEST, event -> {
            if (RadicalTrainerBattleManager.isTestBattle(event.getBattle().getBattleId())) {
               return Unit.INSTANCE;
            } else {
               boolean hasNpcOpponent = event.getLosers().stream().anyMatch(actor -> actor.getType() == ActorType.NPC);
               long now = System.currentTimeMillis();

               for (BattleActor winner : event.getWinners()) {
                  if (winner instanceof PlayerBattleActor playerActor) {
                     ServerPlayer player = playerActor.getEntity();
                     if (player != null) {
                        lastBattleContext.put(player.getUUID(), new BattleContext(hasNpcOpponent, now));
                     }
                  }
               }

               return Unit.INSTANCE;
            }
         });
         hookCobbleDollarsEarnedEvent();
         CobblemonEvents.SHINY_CHANCE_CALCULATION.subscribe(Priority.NORMAL, event -> {
            event.addModificationFunction((chance, player, pokemon) -> player != null && getNearbyCount(player) >= 5 ? chance / 1.25F : chance);
            return Unit.INSTANCE;
         });
      } catch (Throwable var1) {
         System.err.println("[GuildSynergy] Warning: Failed to hook Cobblemon events: " + var1.getMessage());
      }
   }

   @SuppressWarnings("unchecked")
   private static void hookCobbleDollarsEarnedEvent() {
      if (!CobbleDollarsBridge.isAvailable()) {
         return;
      }
      try {
         Class<?> eventsClass = Class.forName("fr.harmex.cobbledollars.common.api.event.CobbleDollarsEvents");
         Field earnedField = eventsClass.getField("COBBLE_DOLLARS_EARNED");
         Object observableObj = earnedField.get(null);
         if (!(observableObj instanceof CancelableObservable<?> rawObservable)) {
            return;
         }
         CancelableObservable<Cancelable> observable = (CancelableObservable<Cancelable>)rawObservable;
         observable.subscribe(Priority.NORMAL, event -> {
            if (event == null || event.isCanceled()) {
               return Unit.INSTANCE;
            }
            try {
               Class<?> evClass = event.getClass();
               Object playerObj = evClass.getMethod("getPlayer").invoke(event);
               if (!(playerObj instanceof ServerPlayer serverPlayer)) {
                  return Unit.INSTANCE;
               }
               Object amountObj = evClass.getMethod("getAmount").invoke(event);
               if (!(amountObj instanceof BigInteger rawAmount) || rawAmount.signum() <= 0) {
                  return Unit.INSTANCE;
               }
               boolean applyMultiplier = false;
               Object applyObj = evClass.getMethod("getApplyMultiplier").invoke(event);
               if (applyObj instanceof Boolean b) {
                  applyMultiplier = b;
               }

               int nearby = getNearbyCount(serverPlayer);
               if (nearby < 1) {
                  lastBattleContext.remove(serverPlayer.getUUID());
                  return Unit.INSTANCE;
               }

               double effective = rawAmount.doubleValue();
               if (applyMultiplier) {
                  effective *= getCobbleDollarsIncomeMultiplier();
               }
               long baseAward = Math.max(1L, Math.round(effective));
               int pct = getMoneyBonusPercent(nearby);
               long bonus = Math.max(1L, Math.round((double)baseAward * ((double)pct / 100.0)));
               long total = baseAward + bonus;

               BattleContext ctx = lastBattleContext.remove(serverPlayer.getUUID());
               boolean isNpc = ctx != null && (System.currentTimeMillis() - ctx.timestampMs) <= BATTLE_CONTEXT_TTL_MS && ctx.isNpc;

               MinecraftServer server = serverPlayer.getServer();
               if (server != null) {
                  server.execute(() -> awardBattleSynergyBonus(serverPlayer, baseAward, pct, bonus, total, isNpc));
               }
            } catch (Throwable ignored) {
            }
            return Unit.INSTANCE;
         });
      } catch (Throwable t) {
         System.err.println("[GuildSynergy] Warning: Failed to hook CobbleDollarsEarnedEvent: " + t.getMessage());
      }
   }

   private static double getCobbleDollarsIncomeMultiplier() {
      try {
         Class<?> cdClass = Class.forName("fr.harmex.cobbledollars.common.CobbleDollars");
         Object instance = cdClass.getField("INSTANCE").get(null);
         Object config = cdClass.getMethod("getConfig").invoke(instance);
         if (config != null) {
            Object mult = config.getClass().getMethod("getCobbleDollarsIncomeMultiplier").invoke(config);
            if (mult instanceof Number n) {
               return Math.max(0.0, n.doubleValue());
            }
         }
      } catch (Throwable ignored) {
      }
      return 1.0;
   }

   public static void setDebugBots(UUID playerUuid, int count) {
      if (count <= 0) {
         debugBots.remove(playerUuid);
      } else {
         debugBots.put(playerUuid, count);
      }
   }

   public static int getDebugBots(UUID playerUuid) {
      return debugBots.getOrDefault(playerUuid, 0);
   }

   public static int getNearbyCount(ServerPlayer player) {
      if (player == null) {
         return 0;
      } else {
         GuildStorage storage = DesgraciamonGuilds.getStorage();
         if (storage == null) {
            return 0;
         } else {
            String guildId = storage.index().playerGuilds.get(player.getUUID().toString());
            if (guildId == null) {
               return 0;
            } else {
               GuildStorage.Guild guild = storage.getGuild(guildId);
               if (guild == null) {
                  return 0;
               } else {
                  int count = 0;
                  MinecraftServer server = player.getServer();
                  if (server != null) {
                     for (GuildStorage.Member member : guild.members.values()) {
                        if (!member.playerUuid.equals(player.getUUID().toString())) {
                           ServerPlayer other = server.getPlayerList().getPlayer(UUID.fromString(member.playerUuid));
                           if (other != null && other.level() == player.level() && other.distanceToSqr(player) <= 1024.0) {
                              count++;
                           }
                        }
                     }
                  }

                  int bots = debugBots.getOrDefault(player.getUUID(), 0);
                  count += bots;
                  return count > 0 ? count + 1 : 0;
               }
            }
         }
      }
   }

   public static float getXpMultiplier(int nearby) {
      return switch (nearby) {
         case 1 -> 1.05F;
         case 2 -> 1.2F;
         case 3 -> 1.35F;
         case 4 -> 1.5F;
         default -> nearby >= 5 ? 1.65F : 1.0F;
      };
   }

   public static int getXpBonusPercent(int nearby) {
      return switch (nearby) {
         case 1 -> 5;
         case 2 -> 20;
         case 3 -> 35;
         case 4 -> 50;
         default -> nearby >= 5 ? 65 : 0;
      };
   }

   public static int getMoneyBonusPercent(int nearby) {
      return switch (nearby) {
         case 1 -> 5;
         case 2 -> 10;
         case 3 -> 20;
         case 4 -> 30;
         default -> nearby >= 5 ? 40 : 0;
      };
   }

   private static void awardBattleSynergyBonus(
      ServerPlayer player, long baseAward, int pct, long bonus, long total, boolean isNpc
   ) {
      if (player == null || player.isRemoved() || !CobbleDollarsBridge.isAvailable() || bonus <= 0L) {
         return;
      }
      try {
         BigInteger current = CobbleDollarsBridge.balance(player);
         CobbleDollarsBridge.setBalance(player, current.add(BigInteger.valueOf(bonus)));
         String targetKey = isNpc ? "synergy.target.npc" : "synergy.target.wild";
         String target = GuildTextCatalog.string(targetKey);
         player.sendSystemMessage(
            GuildTextCatalog.component(
               "synergy.battle_bonus",
               "target", target,
               "base", baseAward,
               "percent", pct,
               "bonus", bonus,
               "total", total
            )
         );
      } catch (Throwable ignored) {
      }
   }

   public static void tick(MinecraftServer server) {
      if (server != null) {
         GuildStorage storage = DesgraciamonGuilds.getStorage();
         if (storage != null) {
            tickCounter++;
            boolean periodicSync = tickCounter % 100 == 0;

            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
               String guildId = storage.index().playerGuilds.get(player.getUUID().toString());
               GuildStorage.Guild guild = guildId != null ? storage.getGuild(guildId) : null;
               int nearby = guild != null ? getNearbyCount(player) : 0;
               int last = lastKnownCounts.getOrDefault(player.getUUID(), 0);
               if (nearby != last || periodicSync) {
                  lastKnownCounts.put(player.getUUID(), nearby);
                  String gName = guild != null ? guild.name : "";
                  String gColor = guild != null && guild.colorHex != null ? guild.colorHex : "#FFFFFF";
                  ServerPlayNetworking.send(player, new GuildSynergyPayload(nearby, gName, gColor));
               }
            }
         }
      }
   }
}
