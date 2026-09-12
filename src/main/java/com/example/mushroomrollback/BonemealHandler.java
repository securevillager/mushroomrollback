package com.example.mushroomrollback;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.IGrowable;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.server.ServerWorld;
import net.minecraftforge.event.entity.player.BonemealEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * 赤キノコ / 茶キノコに骨粉を使った際の巨大化処理をフックし、
 * 1.16で追加された「置換可能ブロックかどうかのチェック」による
 * 保護を無効化する。
 *
 * 手順:
 *  1. 骨粉使用イベント発生時点で、成長し得る範囲のブロックを一旦記憶し
 *     すべて空気に置き換える(=巨大キノコ内部の判定を必ず「置換可能」にする)
 *  2. バニラの IGrowable#grow を直接呼び出し、実際に巨大キノコを生成させる
 *  3. 生成後、キノコが実際には入り込まなかった座標だけ元のブロックへ戻す
 *     (=キノコが実際に到達した座標にあった元ブロックは、
 *       1.16未満と同様に破壊されたままになる)
 *  4. バニラの重複処理を防ぐためイベントをキャンセルし、
 *     骨粉の消費とパーティクル表示は自前で行う
 */
@Mod.EventBusSubscriber(modid = MushroomRollback.MODID)
public class BonemealHandler {

    // キノコ1本が生成し得る最大範囲の目安(余裕を持たせた値)。
    // バニラの HugeMushroomFeatureConfig のデフォルト設定(foliageRadius:2 など)から見て
    // 十分な余白ですが、大きく調整したConfiguredFeatureを使うデータパック等と
    // 組み合わせている場合は値を広げてください。
    private static final int HORIZONTAL_RADIUS = 4;
    private static final int VERTICAL_RANGE = 9;

    @SubscribeEvent
    public static void onBonemeal(BonemealEvent event) {
        World world = event.getWorld();
        if (world.isRemote || !(world instanceof ServerWorld)) {
            return;
        }

        BlockState state = event.getBlock();
        Block block = state.getBlock();

        // 対象は赤キノコ・茶キノコのみ。他のキノコ系MODブロック等には反応しない。
        if (block != Blocks.RED_MUSHROOM && block != Blocks.BROWN_MUSHROOM) {
            return;
        }

        if (!(block instanceof IGrowable)) {
            return;
        }

        ServerWorld serverWorld = (ServerWorld) world;
        IGrowable growable = (IGrowable) block;
        BlockPos pos = event.getPos();
        Random rand = serverWorld.getRandom();

        // バニラと同じ前提条件(暗さなど)を満たさない場合は何もしない
        // → 通常どおりバニラ側の処理に委ねる(イベントをキャンセルしない)
        if (!growable.canGrow(serverWorld, pos, state, serverWorld.isRemote)) {
            return;
        }

        // バニラの成功確率ロジック(ランダム抽選)もそのまま尊重する。
        // ここで失敗した場合はバニラ側に処理を戻し、骨粉消費や
        // 「成長しなかった」表現もバニラに任せる。
        if (!growable.canUseBonemeal(serverWorld, rand, pos, state)) {
            return;
        }

        // --- ここから本処理 ---
        Map<BlockPos, BlockState> saved = new HashMap<>();

        for (int dx = -HORIZONTAL_RADIUS; dx <= HORIZONTAL_RADIUS; dx++) {
            for (int dz = -HORIZONTAL_RADIUS; dz <= HORIZONTAL_RADIUS; dz++) {
                for (int dy = 0; dy <= VERTICAL_RANGE; dy++) {
                    BlockPos p = pos.add(dx, dy, dz);
                    if (p.equals(pos)) {
                        // キノコ自身の座標はgrow()内部で処理されるため触らない
                        continue;
                    }
                    BlockState original = serverWorld.getBlockState(p);
                    if (!serverWorld.isAirBlock(p)) {
                        saved.put(p.toImmutable(), original);
                        // flag 2: クライアントへ通知するがブロック更新(隣接通知)は行わない
                        serverWorld.setBlockState(p, Blocks.AIR.getDefaultState(), 2);
                    }
                }
            }
        }

        // 周囲が(見かけ上)すべて置換可能な状態になったので、
        // バニラの巨大キノコ生成をそのまま呼び出す。
        // → 内部の「置換可能チェック」は常に通過するため、
        //    1.16未満と同じく何でも上書きする挙動になる。
        growable.grow(serverWorld, rand, pos, state);

        // 生成後、実際にはキノコが入り込まなかった座標(まだ空気のまま)だけ
        // 元のブロックへ復元する。キノコが実際に置かれた座標は
        // そのまま(=元のブロックは破壊されたまま)にする。
        for (Map.Entry<BlockPos, BlockState> entry : saved.entrySet()) {
            BlockPos p = entry.getKey();
            if (serverWorld.isAirBlock(p)) {
                serverWorld.setBlockState(p, entry.getValue(), 2);
            }
        }

        // バニラ側の重複処理(canGrowを再チェックして二重成長する等)を防ぐ
        event.setResult(Event.Result.ALLOW);
        event.setCanceled(true);

        // 骨粉パーティクル(バニラのIDと同じ 2005 を使用)
        serverWorld.playEvent(2005, pos, 0);

        // クリエイティブでなければ骨粉を1個消費する
        PlayerEntity player = event.getPlayer();
        ItemStack stack = event.getStack();
        if (player != null && !player.abilities.isCreativeMode && !stack.isEmpty()) {
            stack.shrink(1);
        }
    }
}
