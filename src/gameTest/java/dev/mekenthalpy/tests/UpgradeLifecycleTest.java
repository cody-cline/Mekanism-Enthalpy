package dev.mekenthalpy.tests;

import com.mojang.logging.LogUtils;
import dev.mekenthalpy.item.EnthalpyItems;
import dev.mekenthalpy.menu.MachineAugmentPreview;
import dev.mekenthalpy.upgrade.MachineUpgrades;
import dev.mekenthalpy.upgrade.MachineUpgrades.InstallResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletionException;
import mekanism.api.RelativeSide;
import mekanism.common.content.blocktype.FactoryType;
import mekanism.common.lib.transmitter.TransmissionType;
import mekanism.common.registries.MekanismBlocks;
import mekanism.common.tier.FactoryTier;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.component.config.slot.InventorySlotInfo;
import mekanism.common.tile.factory.TileEntityFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@Mod("mekenthalpytest")
@GameTestHolder("mekenthalpytest")
@PrefixGameTestTemplate(false)
public final class UpgradeLifecycleTest {
    private static final String PACK = "mke-phase2-test";
    private static final String PACK_METADATA = """
            {"pack":{"pack_format":48,"description":"MKE Phase 2 test overrides"}}
            """;

    public UpgradeLifecycleTest() {
        verifyMachineProfile();
        ServerUpgradeConfigTest.watchConfig();
    }

    private static void verifyMachineProfile() {
        var profile = System.getProperty("mekenthalpy.testProfile");
        if (profile == null) {
            return;
        }
        var mods = ModList.get();
        var loaded = new ArrayList<String>();
        var missing = new ArrayList<String>();
        for (String id : System.getProperty("mekenthalpy.requiredTestMods").split(",")) {
            mods.getModContainerById(id).ifPresentOrElse(
                    mod -> loaded.add(id + "=" + mod.getModInfo().getVersion()), () -> missing.add(id));
        }
        if (!missing.isEmpty()) {
            throw new IllegalStateException("Missing mods for machineChecks=" + profile + ": " + missing);
        }
        String excluded = System.getProperty("mekenthalpy.excludedTestMods", "");
        var unexpected = Arrays.stream(excluded.split(",")).filter(id -> !id.isEmpty() && mods.isLoaded(id)).toList();
        if (!unexpected.isEmpty()) {
            throw new IllegalStateException("Unexpected test mods for machineChecks=" + profile + ": " + unexpected);
        }
        LogUtils.getLogger().info("MKE_MACHINE_PROFILE {} active={} excluded={}", profile, loaded, excluded);
    }

    @GameTest(template = "phase2", batch = "bulkEjectionSocket")
    public static void dedicatedSocketMigratesLegacyFactoryAndStillEjects(GameTestHelper test) {
        var pos = new BlockPos(1, 1, 1);
        test.setBlock(pos, MekanismBlocks.getFactory(FactoryTier.BASIC, FactoryType.SMELTING).get());
        TileEntityFactory<?> factory = test.getBlockEntity(pos);
        int socket = MachineUpgrades.EJECTION_SOCKET;
        var ejector = EnthalpyItems.BULK_EJECTION_AUGMENT.toStack(2);
        ejector.set(DataComponents.CUSTOM_NAME, Component.literal("Named legacy ejector"));
        var integral = EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.toStack();
        expect(test, MachineUpgrades.installMachinePart(factory, integral, socket), InstallResult.WRONG_SOCKET);
        expect(test, MachineUpgrades.installMachinePart(factory, ejector, -1), InstallResult.COMPONENT_REQUIRED);
        expect(test, MachineUpgrades.installComponent(factory, integral), InstallResult.INSTALLED);
        expect(test, MachineUpgrades.installAugment(factory, 0, ejector), InstallResult.WRONG_SOCKET);
        expect(test, MachineUpgrades.installMachinePart(factory, ejector, -1), InstallResult.INSTALLED);
        test.assertTrue(ejector.getCount() == 1 && ItemStack.matches(MachineUpgrades.augment(factory, socket), ejector),
                "The shortcut must fit one item into the dedicated socket");

        var level = test.getLevel();
        var saved = factory.saveWithFullMetadata(level.registryAccess());
        var installed = saved.getCompound("neoforge:attachments").getCompound("mekenthalpy:installed_upgrades");
        var augments = installed.getList("augments", Tag.TAG_COMPOUND);
        test.assertTrue(augments.size() == 1 && augments.getCompound(0).getInt("slot") == socket,
                "The dedicated socket must be stored at its own index");
        // Recreate the original attachment format with the ejector in the only unlocked regular slot.
        installed.putInt("version", 1);
        augments.getCompound(0).putInt("slot", 0);
        var restored = (TileEntityFactory<?>) BlockEntity.loadStatic(factory.getBlockPos(), factory.getBlockState(), saved, level.registryAccess());
        level.setBlockEntity(restored);
        test.assertTrue(ItemStack.matches(MachineUpgrades.augment(restored, socket), ejector) && MachineUpgrades.augment(restored, 0).isEmpty(),
                "Migration must move the exact old stack and leave the old socket empty");
        var coil = EnthalpyItems.ENERGY_COIL_AUGMENT.toStack(2);
        expect(test, MachineUpgrades.installAugment(restored, socket, coil), InstallResult.WRONG_SOCKET);
        expect(test, MachineUpgrades.installAugment(restored, 0, coil), InstallResult.INSTALLED);
        restored.getConfig().getConfig(TransmissionType.ITEM).setEjecting(false);
        var preview = MachineAugmentPreview.capture(restored);
        test.assertTrue(coil.getCount() == 1 && preview.sockets() == 1 && preview.ejectionSocket()
                        && preview.activeMask() == 1 && preview.standbyMask() == (1 << socket)
                        && MachineUpgrades.stats(restored).activeAugmentMask() == (1 | 1 << socket),
                "Both parts stay fitted while auto-ejection is off. Only the dedicated ejector waits");

        var savedAgain = restored.saveWithFullMetadata(level.registryAccess());
        var reloaded = (TileEntityFactory<?>) BlockEntity.loadStatic(restored.getBlockPos(), restored.getBlockState(), savedAgain, level.registryAccess());
        level.setBlockEntity(reloaded);
        test.assertTrue(ItemStack.matches(MachineUpgrades.augment(reloaded, 0), coil)
                        && ItemStack.matches(MachineUpgrades.augment(reloaded, socket), ejector),
                "Both parts must read back in their new positions");
        var items = reloaded.getConfig().getConfig(TransmissionType.ITEM);
        items.setDataType(DataType.OUTPUT, RelativeSide.FRONT);
        items.setEjecting(true);
        var active = MachineAugmentPreview.capture(reloaded);
        test.assertTrue(active.activeMask() == (1 | 1 << socket) && active.standbyMask() == 0,
                "The regular slot and the dedicated socket must both be active at a configured outlet");
        var output = ((InventorySlotInfo) items.getSlotInfo(DataType.OUTPUT)).getSlots().getFirst();
        output.setStack(new ItemStack(Items.IRON_INGOT, 64));
        var receiverPos = reloaded.getBlockPos().relative(reloaded.getDirection());
        level.setBlockAndUpdate(receiverPos, Blocks.CHEST.defaultBlockState());
        var chest = (ChestBlockEntity) level.getBlockEntity(receiverPos);
        test.succeedWhen(() -> {
            test.assertTrue(chest.countItem(Items.IRON_INGOT) == 64 && output.isEmpty(), "Await transfer through the configured outlet");
            test.assertTrue(ItemStack.matches(MachineUpgrades.removeAugment(reloaded, socket), ejector)
                            && MachineUpgrades.removeAugment(reloaded, socket).isEmpty() && MachineUpgrades.bulkEjection(reloaded).isEmpty(),
                    "Taking it out must return exactly one original stack and stop batch ejection");
        });
    }

    @GameTest(template = "phase2", timeoutTicks = 1200)
    public static void installSaveReloadAndUninstall(GameTestHelper test) throws IOException {
        BlockPos barrelPos = new BlockPos(0, 1, 0);
        test.setBlock(barrelPos, Blocks.BARREL);
        BlockEntity host = test.getBlockEntity(barrelPos);
        MinecraftServer server = test.getLevel().getServer();
        List<String> originalPacks = List.copyOf(server.getPackRepository().getSelectedIds());
        ItemStack component = new ItemStack(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get(), 2);
        ItemStack augment = new ItemStack(EnthalpyItems.IRON_PLATE.get(), 2);
        augment.set(DataComponents.CUSTOM_NAME, Component.literal("Persistence check"));
        test.assertTrue(BuiltInRegistries.BLOCK_ENTITY_TYPE.containsKey(ResourceLocation.parse("mekanism:energized_smelter")),
                "The default rule must target an existing Mekanism block entity type");
        expect(test, MachineUpgrades.installComponent(host, component), InstallResult.WRONG_MACHINE);
        expect(test, MachineUpgrades.installAugment(host, 0, augment), InstallResult.UNKNOWN_ITEM);
        test.assertTrue(!MachineUpgrades.canInstall(host), "The host has no applicable integral rules for the side tab");
        test.assertTrue(component.getCount() == 2 && augment.getCount() == 2, "Rejected installs must preserve source stacks");
        var catalogue = new MachineUpgrades.AugmentCatalogue(host);
        test.assertTrue(catalogue.entries().isEmpty(), "Unsupported hosts have no compatible augment entries");

        Path pack = server.getWorldPath(LevelResource.DATAPACK_DIR).resolve(PACK);
        Path rules = pack.resolve("data/mekenthalpy/mekenthalpy");
        Path componentRule = rules.resolve("integral_components/hardened_integral_component.json");
        Path augmentRule = rules.resolve("augments/iron_plate.json");
        Files.createDirectories(componentRule.getParent());
        Files.createDirectories(augmentRule.getParent());
        Files.writeString(pack.resolve("pack.mcmeta"), PACK_METADATA);
        writeRules(componentRule, augmentRule, 2, 1.5, 0.8);
        server.getPackRepository().reload();
        List<String> overrides = new ArrayList<>(originalPacks);
        overrides.add("file/" + PACK);

        try {
            server.reloadResources(overrides).join();
            test.assertTrue(MachineUpgrades.canInstall(host), "A newly applicable integral rule must make the host eligible before installation");
            test.assertTrue(catalogue.entries().size() == 1
                            && catalogue.entries().getFirst().availability() == InstallResult.COMPONENT_REQUIRED,
                    "The same compatibility view must pick up a newly applicable augment rule");
            install(test, host, component, augment);
            assertChunkRoundTrip(test, host, augment);
            assertReloads(test, host, server, overrides, pack, componentRule, augmentRule);
            test.assertTrue(catalogue.entries().isEmpty(), "Removing a rule on reload must remove its compatibility entry");
        } finally {
            server.reloadResources(originalPacks).join();
        }
        test.succeed();
    }

    private static void install(GameTestHelper test, BlockEntity host, ItemStack component, ItemStack augment) {
        expect(test, MachineUpgrades.installAugment(host, 0, augment), InstallResult.COMPONENT_REQUIRED);
        expect(test, MachineUpgrades.installComponent(host, component), InstallResult.INSTALLED);
        expect(test, MachineUpgrades.installComponent(host, component), InstallResult.OCCUPIED_SLOT);
        expect(test, MachineUpgrades.installAugment(host, 2, augment), InstallResult.INVALID_SLOT);
        expect(test, MachineUpgrades.installAugment(host, 1, augment), InstallResult.INSTALLED);
        expect(test, MachineUpgrades.installAugment(host, 0, augment), InstallResult.INSTALL_LIMIT);
        test.assertTrue(component.getCount() == 1 && augment.getCount() == 1, "Each successful install must consume exactly one item");
        assertStats(test, host, 2, 150, 80);
        var stats = MachineUpgrades.stats(host);
        test.assertTrue(stats.energyPerTick(1) == 1 && stats.energyPerTick(0) == 0, "Energy rounding must preserve the positive minimum and zero");
        test.assertTrue(stats.energyCapacity(Long.MAX_VALUE) == Long.MAX_VALUE, "Capacity must saturate without overflowing");
        MachineUpgrades.augment(host, 1).shrink(1);
        test.assertTrue(!MachineUpgrades.augment(host, 1).isEmpty(), "Reading state must not share the installed item stack");
    }

    private static void assertChunkRoundTrip(GameTestHelper test, BlockEntity host, ItemStack augment) {
        ServerLevel level = test.getLevel();
        level.getChunkSource().save(true);
        BlockPos pos = host.getBlockPos();
        CompoundTag chunk = level.getChunkSource().chunkMap.read(new ChunkPos(pos)).join().orElseThrow();
        CompoundTag saved = chunk.getList("block_entities", Tag.TAG_COMPOUND).stream()
                .map(CompoundTag.class::cast)
                .filter(tag -> tag.getInt("x") == pos.getX() && tag.getInt("y") == pos.getY() && tag.getInt("z") == pos.getZ())
                .findFirst().orElseThrow();
        BlockEntity restored = BlockEntity.loadStatic(pos, host.getBlockState(), saved, level.registryAccess());
        test.assertTrue(restored != null && restored != host, "A new block entity must load from the saved region file");
        restored.setLevel(level);
        test.assertTrue(MachineUpgrades.component(restored).is(EnthalpyItems.HARDENED_INTEGRAL_COMPONENT.get()),
                "The component must survive the chunk save and load");
        test.assertTrue(ItemStack.matches(MachineUpgrades.augment(restored, 1), augment),
                "The augment, its original slot and its custom name must survive the chunk save and load");
        assertStats(test, restored, 2, 150, 80);
    }

    private static void assertReloads(GameTestHelper test, BlockEntity host, MinecraftServer server, List<String> overrides,
                                      Path pack, Path componentRule, Path augmentRule) throws IOException {
        writeRules(componentRule, augmentRule, 1, 2.0, 0.6);
        server.reloadResources(overrides).join();
        assertStats(test, host, 1, 200, 100);
        ItemStack extra = new ItemStack(EnthalpyItems.IRON_PLATE.get());
        expect(test, MachineUpgrades.installAugment(host, 0, extra), InstallResult.OVER_CAPACITY);
        ItemStack recovered = MachineUpgrades.removeAugment(host, 1);
        test.assertTrue(recovered.getCount() == 1 && recovered.has(DataComponents.CUSTOM_NAME), "The deactivated augment must be returned exactly once");
        test.assertTrue(MachineUpgrades.removeAugment(host, 1).isEmpty(), "Repeated removal must return no item");
        expect(test, MachineUpgrades.installAugment(host, 0, recovered), InstallResult.INSTALLED);
        assertStats(test, host, 1, 200, 60);

        writeRules(componentRule, augmentRule, 0, 3.0, 1.1);
        try {
            server.reloadResources(overrides).join();
            test.fail("An invalid efficiency multiplier should fail the entire resource reload");
        } catch (CompletionException expected) {
            test.assertTrue(expected.getCause().getMessage().contains("Invalid MKE upgrade rule"), "The load failure must identify the bad rule");
        }
        assertStats(test, host, 1, 200, 60);

        writeRules(componentRule, augmentRule, 1, 2.0, 0.6);
        ItemStack removedComponent = MachineUpgrades.removeComponent(host);
        test.assertTrue(removedComponent.getCount() == 1 && MachineUpgrades.removeComponent(host).isEmpty(),
                "The original component must be returned once");
        assertStats(test, host, 0, 100, 100);
        expect(test, MachineUpgrades.installComponent(host, removedComponent), InstallResult.INSTALLED);
        assertStats(test, host, 1, 200, 60);

        Files.delete(augmentRule);
        server.reloadResources(overrides).join();
        assertStats(test, host, 1, 200, 100);
        expect(test, MachineUpgrades.installAugment(host, 0, extra), InstallResult.UNKNOWN_ITEM);
        test.assertTrue(MachineUpgrades.removeAugment(host, 0).has(DataComponents.CUSTOM_NAME),
                "Removing an augment definition must preserve the installed item for recovery");
        MachineUpgrades.removeComponent(host);
        test.assertTrue(MachineUpgrades.component(host).isEmpty() && MachineUpgrades.augment(host, 0).isEmpty(),
                "Uninstalling the last parts must clear the attachment's installed state");
    }

    private static void assertStats(GameTestHelper test, BlockEntity host, int slots, long capacity, long usage) {
        var stats = MachineUpgrades.stats(host);
        test.assertTrue(stats.slots() == slots, "Expected " + slots + " slots, got " + stats.slots());
        test.assertTrue(stats.energyCapacity(100) == capacity, "Expected capacity " + capacity + ", got " + stats.energyCapacity(100));
        test.assertTrue(stats.energyPerTick(100) == usage, "Expected energy per tick " + usage + ", got " + stats.energyPerTick(100));
    }

    private static void expect(GameTestHelper test, InstallResult actual, InstallResult expected) {
        test.assertTrue(actual == expected, "Expected " + expected + ", got " + actual);
    }

    private static void writeRules(Path component, Path augment, int slots, double capacity, double usage) throws IOException {
        Files.writeString(component, """
                {"machine_types":["minecraft:barrel"],"augment_slots":%d,"energy_capacity_multiplier":%s}
                """.formatted(slots, capacity));
        Files.writeString(augment, """
                {
                  "machine_types":["minecraft:barrel"],
                  "required_component":"mekenthalpy:hardened_integral_component",
                  "max_per_machine":1,
                  "energy_usage_multiplier":%s
                }
                """.formatted(usage));
    }
}
