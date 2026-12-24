package dev.mekenthalpy.material;

import com.mojang.serialization.MapCodec;
import dev.mekenthalpy.Enthalpy;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import mekanism.common.registration.impl.ChemicalDeferredRegister;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.world.level.block.state.BlockState;

public final class FoundationMaterials {
    public enum Metal {
        SILVER("silver", 0xB9D1E3, true),
        NICKEL("nickel", 0xB5B78D, true),
        INVAR("invar", 0xA4A897, false),
        ELECTRUM("electrum", 0xE7C76A, false),
        CONSTANTAN("constantan", 0xB28855, false),
        SIGNALUM("signalum", 0xE98246, false),
        LUMIUM("lumium", 0xF5D888, false),
        ENDERIUM("enderium", 0x4AAB9A, false);

        public final String id;
        private final int tint;
        private final boolean mined;

        Metal(String id, int tint, boolean mined) {
            this.id = id;
            this.tint = tint;
            this.mined = mined;
        }

        public String ingot() {
            return id + "_ingot";
        }

        public String dust() {
            return id + "_dust";
        }
    }

    private static final List<String> AMPLIFIER_METALS = List.of("soul_infused", "twinite", "shellite", "dragonsteel",
            "abyssal", "prismalium", "melodium", "stellarium");
    public static final List<String> MINED = List.of("silver", "nickel", "apatite", "cinnabar", "sulfur");
    private static final List<String> FORM_SUFFIXES = List.of("ingot", "dust", "nugget", "plate", "gear");
    private static final List<String> PROCESS_PREFIXES = List.of("clump", "shard", "dirty_dust", "crystal");

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Enthalpy.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Enthalpy.MOD_ID);
    private static final ChemicalDeferredRegister CHEMICALS = new ChemicalDeferredRegister(Enthalpy.MOD_ID);
    private static final Map<String, DeferredBlock<Block>> REGISTERED_BLOCKS = new LinkedHashMap<>();

    static {
        ITEMS.registerSimpleItem("slag");
        for (String recovered : List.of("rich_slag", "cinnabar_dust", "copper_nugget", "apatite_dust", "ender_pearl_dust")) {
            ITEMS.registerSimpleItem(recovered);
        }
        for (String part : List.of("copper_plate", "copper_gear", "gold_gear", "steel_plate", "tin_gear", "lead_plate", "lead_gear", "bronze_plate")) {
            ITEMS.registerSimpleItem(part);
        }
        ITEMS.registerSimpleItem("netherite_nugget");
        ITEMS.registerSimpleItem("sulfur_crystal");
        for (var glass : ReinforcedGlassBlock.Finish.values()) {
            block(glass.getSerializedName() + "_glass", () -> new ReinforcedGlassBlock(glass.properties(), glass));
        }
        for (String ore : MINED) {
            block(ore + "_ore", BlockBehaviour.Properties.ofFullCopy(Blocks.IRON_ORE));
            block("deepslate_" + ore + "_ore", BlockBehaviour.Properties.ofFullCopy(Blocks.DEEPSLATE_IRON_ORE));
        }
        for (String mineral : List.of("apatite", "cinnabar")) {
            ITEMS.registerSimpleItem(mineral);
            storage(mineral + "_block");
        }
        for (String gem : List.of("diamond", "emerald", "lapis")) {
            ITEMS.registerSimpleItem(gem + "_gear");
        }
        block("sulfur_block", () -> new SulfurStorageBlock(BlockBehaviour.Properties.of().strength(3F, 3F)
                .sound(SoundType.STONE).requiresCorrectToolForDrops()), 12_000);
        for (Metal metal : Metal.values()) {
            for (String form : FORM_SUFFIXES) {
                ITEMS.registerSimpleItem(metal.id + "_" + form);
            }
            registerMetalStorage(metal);
            if (metal.mined) {
                ITEMS.registerSimpleItem("raw_" + metal.id);
                storage("raw_" + metal.id + "_block");
                for (String prefix : PROCESS_PREFIXES) {
                    ITEMS.registerSimpleItem(prefix + "_" + metal.id);
                }
                CHEMICALS.registerSlurry(metal.id, builder -> builder.tint(metal.tint));
            }
        }
        ITEMS.registerSimpleItem("soul_sand_dust");
        ITEMS.registerSimpleItem("ancient_dust");
        for (String metal : AMPLIFIER_METALS) {
            for (String form : List.of("ingot", "dust", "nugget")) {
                ITEMS.registerSimpleItem(metal + "_" + form);
            }
            if (!metal.equals("stellarium")) {
                ITEMS.registerSimpleItem(metal + "_gear");
            }
            storage(metal + "_block");
        }
    }

    private FoundationMaterials() {
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        CHEMICALS.register(bus);
        ReinforcedGlassBlock.register(bus);
    }

    public static Block block(String name) {
        return REGISTERED_BLOCKS.get(name).get();
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Enthalpy.MOD_ID, path);
    }

    private static void block(String name, BlockBehaviour.Properties properties) {
        block(name, () -> new Block(properties));
    }

    private static void block(String name, Supplier<Block> constructor) {
        block(name, constructor, 0);
    }

    private static void block(String name, Supplier<Block> constructor, int fuelTicks) {
        var block = BLOCKS.register(name, constructor);
        REGISTERED_BLOCKS.put(name, block);
        ITEMS.register(name, () -> fuelTicks == 0 ? new BlockItem(block.get(), new Item.Properties()) : new FuelBlockItem(block.get(), fuelTicks));
    }

    private static void registerMetalStorage(Metal metal) {
        var finish = switch (metal) {
            case SIGNALUM -> ReinforcedGlassBlock.Finish.SIGNALUM;
            case LUMIUM -> ReinforcedGlassBlock.Finish.LUMIUM;
            case ENDERIUM -> ReinforcedGlassBlock.Finish.ENDERIUM;
            default -> null;
        };
        if (finish == null) {
            storage(metal.id + "_block");
        } else {
            block(metal.id + "_block", () -> new FunctionalAlloyBlock(finish.solidProperties(), finish));
        }
    }

    private static void storage(String name) {
        block(name, BlockBehaviour.Properties.of().strength(4F, 6F).sound(SoundType.METAL).requiresCorrectToolForDrops());
    }

    private static final class SulfurStorageBlock extends Block {
        private static final MapCodec<SulfurStorageBlock> CODEC = simpleCodec(SulfurStorageBlock::new);

        private SulfurStorageBlock(Properties properties) {
            super(properties);
        }

        @Override
        protected MapCodec<SulfurStorageBlock> codec() {
            return CODEC;
        }

        @Override
        public boolean isFireSource(BlockState state, LevelReader level, BlockPos pos, Direction side) {
            return side == Direction.UP;
        }
    }
}
