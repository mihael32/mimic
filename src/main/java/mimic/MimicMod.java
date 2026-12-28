package mimic;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.arguments.EntityArgument;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.levelgen.Heightmap;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public class MimicMod implements ModInitializer {
    public static EntityType<MimicEntity> MIMIC;

    @Override
    public void onInitialize() {
        MIMIC = Registry.register(BuiltInRegistries.ENTITY_TYPE, new ResourceLocation("mimic", "mimic"),
                EntityType.Builder.of(MimicEntity::new, MobCategory.MONSTER)
                        .sized(0.6f, 1.8f).clientTrackingRange(10).build("mimic"));
        FabricDefaultAttributeRegistry.register(MIMIC, MimicEntity.attributes());

        SpawnPlacements.register(MIMIC, SpawnPlacements.Type.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Monster::checkMonsterSpawnRules);
        BiomeModifications.addSpawn(BiomeSelectors.foundInOverworld(), MobCategory.MONSTER, MIMIC, 5, 1, 1);

        CommandRegistrationCallback.EVENT.register((dispatcher, access, env) -> dispatcher.register(
                literal("mimic")
                        .then(literal("spawn").requires(s -> s.hasPermission(2)).executes(c -> spawn(c, c.getSource().getPlayerOrException()))
                                .then(argument("who", EntityArgument.player())
                                        .executes(c -> spawn(c, EntityArgument.getPlayer(c, "who")))))
                        .then(literal("voice")
                                .then(literal("on").executes(c -> voice(c, true)))
                                .then(literal("off").executes(c -> voice(c, false))))));

        ServerTickEvents.END_SERVER_TICK.register(VoiceMemory::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> VoiceMemory.forget(handler.getPlayer().getUUID()));
    }

    private static int spawn(CommandContext<CommandSourceStack> c, ServerPlayer copy) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        MimicEntity m = MIMIC.create(p.serverLevel());
        if (m == null) return 0;
        var look = p.getLookAngle();
        m.moveTo(p.getX() + look.x * 8, p.getY(), p.getZ() + look.z * 8, 0, 0);
        m.setTargetPlayer(copy.getUUID());
        p.serverLevel().addFreshEntity(m);
        return 1;
    }

    private static int voice(CommandContext<CommandSourceStack> c, boolean on) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        if (on) VoiceMemory.allow(p.getUUID()); else VoiceMemory.forget(p.getUUID());
        c.getSource().sendSuccess(() -> Component.literal(on
                ? "The Mimic is listening. It may copy your voice. /mimic voice off to stop."
                : "The Mimic forgot your voice."), false);
        return 1;
    }
}
