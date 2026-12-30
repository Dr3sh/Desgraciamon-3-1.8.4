package com.desgraciamon.economy

import com.desgraciamon.badges.AdminAuth
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import com.mojang.brigadier.CommandDispatcher
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.arguments.coordinates.BlockPosArgument
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.JukeboxBlock
import net.minecraft.world.level.block.entity.JukeboxBlockEntity
import net.minecraft.world.level.storage.LevelResource
import net.minecraft.world.phys.HitResult
import org.slf4j.LoggerFactory
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

data class LoopedJukeboxPos(
    val dimension: String = "minecraft:overworld",
    val x: Int = 0,
    val y: Int = 0,
    val z: Int = 0
)

/**
 * Administra jukeboxes configuradas en loop infinito por mundo.
 * Cada segundo revisa las jukeboxes cargadas y reinicia el disco si terminó.
 */
object JukeboxLoopManager {
    private val logger = LoggerFactory.getLogger("desgraciamon4-jukebox")
    private val gson = GsonBuilder().setPrettyPrinting().create()
    private val loops = CopyOnWriteArrayList<LoopedJukeboxPos>()
    private var saveFile: File? = null

    fun initForServer(server: MinecraftServer) {
        val worldRoot = server.getWorldPath(LevelResource.ROOT).toFile()
        saveFile = File(worldRoot, "desgraciamon_jukebox_loops.json")
        load()
    }

    private fun load() {
        loops.clear()
        val file = saveFile ?: return
        if (!file.exists()) return
        try {
            val type = object : TypeToken<List<LoopedJukeboxPos>>() {}.type
            val loaded: List<LoopedJukeboxPos>? = file.reader(Charsets.UTF_8).use { gson.fromJson(it, type) }
            if (loaded != null) {
                loops.addAll(loaded)
            }
            logger.info("Cargadas ${loops.size} jukeboxes en loop.")
        } catch (e: Throwable) {
            logger.error("Error cargando desgraciamon_jukebox_loops.json", e)
        }
    }

    fun save() {
        val file = saveFile ?: return
        try {
            file.parentFile?.mkdirs()
            file.writeText(gson.toJson(loops.toList()), Charsets.UTF_8)
        } catch (e: Throwable) {
            logger.error("Error guardando desgraciamon_jukebox_loops.json", e)
        }
    }

    fun tick(server: MinecraftServer) {
        if (loops.isEmpty()) return
        for (entry in loops) {
            val rl = ResourceLocation.tryParse(entry.dimension) ?: continue
            val key: ResourceKey<Level> = ResourceKey.create(Registries.DIMENSION, rl)
            val level = server.getLevel(key) ?: continue
            val pos = BlockPos(entry.x, entry.y, entry.z)
            if (!level.isLoaded(pos)) continue

            val be = level.getBlockEntity(pos) as? JukeboxBlockEntity ?: continue
            if (!be.theItem.isEmpty && !be.songPlayer.isPlaying) {
                be.tryForcePlaySong()
            }
        }
    }

    private fun findTargetJukebox(player: ServerPlayer): Pair<Level, BlockPos>? {
        val level = player.serverLevel()
        val eyePos = player.eyePosition
        val lookVec = player.lookAngle
        val endPos = eyePos.add(lookVec.scale(10.0))
        val hit = level.clip(ClipContext(eyePos, endPos, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player))
        if (hit.type != HitResult.Type.BLOCK) return null
        val pos = hit.blockPos
        if (level.getBlockState(pos).block !is JukeboxBlock) return null
        return level to pos
    }

    private fun toEntry(level: Level, pos: BlockPos): LoopedJukeboxPos {
        return LoopedJukeboxPos(level.dimension().location().toString(), pos.x, pos.y, pos.z)
    }

    private fun toggleLoop(source: CommandSourceStack, level: Level, pos: BlockPos): Int {
        if (level.getBlockState(pos).block !is JukeboxBlock) {
            source.sendFailure(Component.literal("§cEl bloque en ${pos.x}, ${pos.y}, ${pos.z} no es una jukebox."))
            return 0
        }
        val entry = toEntry(level, pos)
        val existed = loops.removeIf { it == entry }
        if (existed) {
            save()
            source.sendSuccess({
                Component.literal("§eLoop desactivado para la jukebox en §f${pos.x}, ${pos.y}, ${pos.z} §7(${entry.dimension}).")
            }, true)
        } else {
            loops.add(entry)
            save()
            val be = level.getBlockEntity(pos) as? JukeboxBlockEntity
            if (be != null && !be.theItem.isEmpty && !be.songPlayer.isPlaying) {
                be.tryForcePlaySong()
            }
            source.sendSuccess({
                Component.literal("§aLoop activado para la jukebox en §f${pos.x}, ${pos.y}, ${pos.z} §7(${entry.dimension}).")
            }, true)
        }
        return 1
    }

    private fun disableLoop(source: CommandSourceStack, level: Level, pos: BlockPos): Int {
        val entry = toEntry(level, pos)
        val removed = loops.removeIf { it == entry }
        if (removed) {
            save()
            source.sendSuccess({
                Component.literal("§eLoop desactivado para la jukebox en §f${pos.x}, ${pos.y}, ${pos.z} §7(${entry.dimension}).")
            }, true)
            return 1
        }
        source.sendFailure(Component.literal("§cEsa jukebox no estaba configurada en loop."))
        return 0
    }

    fun registerCommands(dispatcher: CommandDispatcher<CommandSourceStack>) {
        val cmd = Commands.literal("jukebox")
            .requires { AdminAuth.isAdminSource(it) }
            .then(Commands.literal("loop")
                .executes { ctx ->
                    val player = ctx.source.playerOrException
                    val target = findTargetJukebox(player)
                    if (target == null) {
                        ctx.source.sendFailure(Component.literal("§cMira directamente a una jukebox (máx. 10 bloques) o especifica coordenadas: /jukebox loop <x> <y> <z>."))
                        return@executes 0
                    }
                    toggleLoop(ctx.source, target.first, target.second)
                }
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                    .executes { ctx ->
                        val pos = BlockPosArgument.getLoadedBlockPos(ctx, "pos")
                        toggleLoop(ctx.source, ctx.source.level, pos)
                    }
                )
            )
            .then(Commands.literal("unloop")
                .executes { ctx ->
                    val player = ctx.source.playerOrException
                    val target = findTargetJukebox(player)
                    if (target == null) {
                        ctx.source.sendFailure(Component.literal("§cMira directamente a una jukebox (máx. 10 bloques) o especifica coordenadas: /jukebox unloop <x> <y> <z>."))
                        return@executes 0
                    }
                    disableLoop(ctx.source, target.first, target.second)
                }
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                    .executes { ctx ->
                        val pos = BlockPosArgument.getBlockPos(ctx, "pos")
                        disableLoop(ctx.source, ctx.source.level, pos)
                    }
                )
            )
            .then(Commands.literal("list")
                .executes { ctx ->
                    if (loops.isEmpty()) {
                        ctx.source.sendSuccess({ Component.literal("§7No hay ninguna jukebox en loop configurada.") }, false)
                    } else {
                        val lines = loops.joinToString("\n") { "§8- §e${it.x}, ${it.y}, ${it.z} §7(${it.dimension})" }
                        ctx.source.sendSuccess({ Component.literal("§6§l[Jukeboxes en Loop (${loops.size})]\n$lines") }, false)
                    }
                    1
                }
            )
        dispatcher.register(cmd)
    }
}
