package com.goodcontent.spiritshardtrading.ops;

import com.goodcontent.spiritshardtrading.config.EconomyConfig;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Permissioned server command for the owner observational export. */
public final class ObservationalExportCommand {
    private ObservationalExportCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("spirit_shard_trading")
                .then(Commands.literal("export")
                        .requires(source -> source.hasPermission(2))
                        .executes(context -> export(context.getSource()))));
    }

    private static int export(CommandSourceStack source) {
        return emit(EconomyConfig.observationalExportEnabled(), () -> {
            var observations = ObservationalEconomyData.get(source.getServer().overworld());
            return ObservationalSpiritExport.json(true, 2, observations.released(), observations.exchanges(),
                    observations.activity(), observations.regional(), observations.purchases());
        }, json -> source.sendSuccess(() -> Component.literal(json), false),
                message -> source.sendFailure(Component.literal(message)));
    }

    static int emit(boolean enabled, Supplier<String> snapshot, Consumer<String> success, Consumer<String> failure) {
        if (!enabled) {
            failure.accept("Observational export is disabled by server config.");
            return 0;
        }
        String json = snapshot.get();
        if (json.isEmpty()) {
            failure.accept("Observational snapshot could not be exported.");
            return 0;
        }
        success.accept(json);
        return 1;
    }
}
