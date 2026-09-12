package com.example.mushroomrollback;

import net.minecraftforge.fml.common.Mod;

/**
 * 1.16世代で修正された「巨大キノコ(赤/茶キノコ)成長時に
 * エンドポータルフレーム等を上書き破壊できてしまう」挙動を
 * ロールバックするMod。
 *
 * 実装方針:
 * 内部の HugeMushroomFeature 等をMixinで直接書き換えるのではなく、
 * Forgeが公開している BonemealEvent をフックし、
 * キノコの成長範囲を「一時的に空気ブロックへ退避」→「バニラの成長処理を実行」
 * →「成長で使われなかった座標のみ元のブロックへ復元」
 * という手順を踏むことで、修正前と同じ「何でも上書きしてしまう」挙動を
 * 内部実装(難読化名)に依存せず再現しています。
 *
 * 実際の処理は {@link BonemealHandler} を参照してください。
 */
@Mod(MushroomRollback.MODID)
public class MushroomRollback {

    public static final String MODID = "mushroomrollback";

    public MushroomRollback() {
        // このMod自体は特別な初期化を必要としません。
        // BonemealHandler は @Mod.EventBusSubscriber で自動登録されます。
    }
}
