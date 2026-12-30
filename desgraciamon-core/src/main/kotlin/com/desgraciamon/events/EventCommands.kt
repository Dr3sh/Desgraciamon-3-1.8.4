package com.desgraciamon.events

import com.desgraciamon.badges.AdminAuth
import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.SharedSuggestionProvider
import net.minecraft.commands.arguments.EntityArgument
import net.minecraft.network.chat.Component
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

object EventCommands {
    private val DIFFICULTIES = listOf("base", "medio", "alto", "elite")
    private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss")

    fun register(dispatcher: CommandDispatcher<CommandSourceStack>) {
        dispatcher.register(
            Commands.literal("evento")
                .requires { AdminAuth.isAdminSource(it) }
                .then(
                    Commands.literal("iniciar")
                        .then(
                            Commands.argument("id", StringArgumentType.word())
                                .suggests { _, builder ->
                                    SharedSuggestionProvider.suggest(EventStore.events.map { it.id }, builder)
                                }
                                .executes { ctx ->
                                    val id = StringArgumentType.getString(ctx, "id")
                                    val def = EventStore.events.firstOrNull { it.id.equals(id, ignoreCase = true) }
                                    if (def == null) {
                                        ctx.source.sendFailure(Component.literal("§cNo existe un evento con ID '$id'."))
                                        return@executes 0
                                    }
                                    TimedEventManager.startEvent(def, countAsDaily = false)
                                    ctx.source.sendSuccess(
                                        { Component.literal("§6[Evento] §aEvento '${def.id}' (${def.difficulty.name}) iniciado.") },
                                        true
                                    )
                                    1
                                }
                        )
                )
                .then(
                    Commands.literal("aleatorio")
                        .executes { ctx ->
                            val picked = TimedEventManager.pickDailyRandomEvent(respectDailyVariety = false)
                            if (picked == null) {
                                ctx.source.sendFailure(Component.literal("§cNo hay eventos disponibles en el catálogo."))
                                return@executes 0
                            }
                            TimedEventManager.startEvent(picked, countAsDaily = false)
                            ctx.source.sendSuccess(
                                { Component.literal("§6[Evento] §aEvento aleatorio '${picked.id}' (${picked.difficulty.name}) iniciado.") },
                                true
                            )
                            1
                        }
                        .then(
                            Commands.argument("dificultad", StringArgumentType.word())
                                .suggests { _, builder -> SharedSuggestionProvider.suggest(DIFFICULTIES, builder) }
                                .executes { ctx ->
                                    val rawDiff = StringArgumentType.getString(ctx, "dificultad").trim().uppercase()
                                    val diff = parseDifficulty(rawDiff)
                                    if (diff == null) {
                                        ctx.source.sendFailure(Component.literal("§cDificultad inválida. Usa: base, medio, alto o elite."))
                                        return@executes 0
                                    }
                                    val picked = TimedEventManager.pickDailyRandomEvent(
                                        difficultyFilter = diff,
                                        respectDailyVariety = false
                                    )
                                    if (picked == null) {
                                        ctx.source.sendFailure(Component.literal("§cNo hay eventos de dificultad $diff."))
                                        return@executes 0
                                    }
                                    TimedEventManager.startEvent(picked, countAsDaily = false)
                                    ctx.source.sendSuccess(
                                        { Component.literal("§6[Evento] §aEvento aleatorio '${picked.id}' ($diff) iniciado.") },
                                        true
                                    )
                                    1
                                }
                        )
                )
                .then(
                    Commands.literal("detener")
                        .executes { ctx ->
                            if (TimedEventManager.stopActiveEventByAdmin()) {
                                ctx.source.sendSuccess({ Component.literal("§6[Evento] §eEvento activo detenido.") }, true)
                                1
                            } else {
                                ctx.source.sendFailure(Component.literal("§cNo hay ningún evento activo en este momento."))
                                0
                            }
                        }
                )
                .then(
                    Commands.literal("timer")
                        .then(
                            Commands.literal("reiniciar")
                                .executes { ctx ->
                                    if (TimedEventManager.restartActiveTimer()) {
                                        ctx.source.sendSuccess({ Component.literal("§6[Evento] §aTimer reiniciado a su duración original.") }, true)
                                        1
                                    } else {
                                        ctx.source.sendFailure(Component.literal("§cNo hay ningún evento activo."))
                                        0
                                    }
                                }
                        )
                        .then(
                            Commands.literal("fijar")
                                .then(
                                    Commands.argument("minutos", IntegerArgumentType.integer(1, 1440))
                                        .executes { ctx ->
                                            val mins = IntegerArgumentType.getInteger(ctx, "minutos")
                                            if (TimedEventManager.restartActiveTimer(mins * 60)) {
                                                ctx.source.sendSuccess({ Component.literal("§6[Evento] §aTimer fijado a $mins minuto(s).") }, true)
                                                1
                                            } else {
                                                ctx.source.sendFailure(Component.literal("§cNo hay ningún evento activo."))
                                                0
                                            }
                                        }
                                )
                        )
                )
                .then(
                    Commands.literal("meta")
                        .then(
                            Commands.argument("cantidad", IntegerArgumentType.integer(1, 1_000_000))
                                .executes { ctx ->
                                    val amount = IntegerArgumentType.getInteger(ctx, "cantidad")
                                    if (TimedEventManager.setActiveTargetAmount(amount)) {
                                        ctx.source.sendSuccess({ Component.literal("§6[Evento] §aMeta actualizada a $amount.") }, true)
                                        1
                                    } else {
                                        ctx.source.sendFailure(Component.literal("§cNo hay ningún evento activo."))
                                        0
                                    }
                                }
                        )
                )
                .then(
                    Commands.literal("progreso")
                        .then(
                            Commands.argument("jugador", EntityArgument.player())
                                .then(
                                    Commands.argument("cantidad", IntegerArgumentType.integer(0, 1_000_000))
                                        .executes { ctx ->
                                            val target = EntityArgument.getPlayer(ctx, "jugador")
                                            val amount = IntegerArgumentType.getInteger(ctx, "cantidad")
                                            if (TimedEventManager.debugSetProgress(target, amount)) {
                                                ctx.source.sendSuccess(
                                                    { Component.literal("§6[Evento] §aProgreso de ${target.gameProfile.name} fijado en $amount.") },
                                                    true
                                                )
                                                1
                                            } else {
                                                ctx.source.sendFailure(Component.literal("§cNo hay ningún evento activo."))
                                                0
                                            }
                                        }
                                )
                        )
                )
                .then(
                    Commands.literal("reprogramar")
                        .executes { ctx ->
                            TimedEventManager.ensureDailySchedule(forceReschedule = true)
                            val count = EventStore.state.scheduledEpochSeconds.size
                            ctx.source.sendSuccess(
                                { Component.literal("§6[Evento] §aHorarios aleatorios de hoy reprogramados ($count pendiente(s)).") },
                                true
                            )
                            1
                        }
                )
                .then(
                    Commands.literal("estado")
                        .executes { ctx ->
                            val st = EventStore.state
                            val active = st.activeEvent
                            val zone = TimedEventManager.resolveZoneId()
                            val nowTime = ZonedDateTime.now(zone).format(TIME_FMT)
                            if (active != null) {
                                val remSec = ((active.endsAtEpochMs - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
                                val h = remSec / 3600L
                                val m = (remSec % 3600L) / 60L
                                val s = remSec % 60L
                                val remStr = "%02d:%02d:%02d".format(h, m, s)
                                ctx.source.sendSuccess({
                                    Component.literal(
                                        "§6[Evento] §fActivo: §e${active.definition.id} §7(${active.definition.difficulty}) " +
                                            "§f| Meta: §e${active.targetAmount} §f| Restante: §a$remStr §f| Ganadores: §e${active.winners.size} §7(VE: $nowTime)"
                                    )
                                }, false)
                            } else {
                                ctx.source.sendSuccess({
                                    Component.literal(
                                        "§6[Evento] §fSin evento activo. Hoy ejecutados: §e${st.completedTodayCount}/${EventStore.settings.eventsPerDay} " +
                                            "§f| Pendientes hoy: §e${st.scheduledEpochSeconds.size} §7(Hora VE: $nowTime)"
                                    )
                                }, false)
                            }
                            1
                        }
                )
                .then(
                    Commands.literal("recargar")
                        .executes { ctx ->
                            EventStore.loadAll()
                            TimedEventManager.syncAllPlayers()
                            ctx.source.sendSuccess(
                                {
                                    Component.literal(
                                        "§6[Evento] §aConfiguración recargada (${EventStore.events.size} eventos, ${EventStore.rewards.size} prize pools)."
                                    )
                                },
                                true
                            )
                            1
                        }
                )
        )
    }

    private fun parseDifficulty(raw: String): EventDifficulty? = when (raw) {
        "BASE", "FACIL", "FÁCIL" -> EventDifficulty.BASE
        "MEDIO", "MEDIUM" -> EventDifficulty.MEDIO
        "ALTO", "HIGH" -> EventDifficulty.ALTO
        "ELITE", "ÉLITE" -> EventDifficulty.ELITE
        else -> null
    }
}
