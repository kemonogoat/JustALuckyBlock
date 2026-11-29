package com.justaluckyblock;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.fml.loading.FMLPaths;

/** /luckyblock race map: vista desde arriba del circuito en config/justaluckyblock/map.png (para revisarlo). */
final class LuckyMap {
    private LuckyMap() {}

    static Path export(ServerLevel l, int x0, int x1, int z0, int z1) throws Exception {
        BufferedImage img = new BufferedImage(x1 - x0, z1 - z0, BufferedImage.TYPE_INT_RGB);
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int cx = x0 >> 4; cx <= (x1 - 1) >> 4; cx++)
            for (int cz = z0 >> 4; cz <= (z1 - 1) >> 4; cz++) {
                LevelChunk ch = l.getChunk(cx, cz);
                for (int dx = 0; dx < 16; dx++)
                    for (int dz = 0; dz < 16; dz++) {
                        int x = (cx << 4) + dx, z = (cz << 4) + dz;
                        if (x < x0 || x >= x1 || z < z0 || z >= z1) continue;
                        int y = ch.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                        int rgb = 0x9DB8FF;
                        if (y > l.getMinBuildHeight()) {
                            MapColor mc = ch.getBlockState(mp.set(x, y, z)).getMapColor(l, mp);
                            int c = mc == MapColor.NONE ? 0x808080 : mc.col;
                            double k = Math.max(0.35, Math.min(1.3, 0.55 + (y - 85) / 70.0));
                            rgb = (int) Math.min(255, ((c >> 16) & 255) * k) << 16 | (int) Math.min(255, ((c >> 8) & 255) * k) << 8 | (int) Math.min(255, (c & 255) * k);
                        }
                        img.setRGB(x - x0, z - z0, rgb);
                    }
            }
        Path out = FMLPaths.CONFIGDIR.get().resolve(JustALuckyBlock.ID).resolve("map.png");
        Files.createDirectories(out.getParent());
        ImageIO.write(img, "png", out.toFile());
        return out;
    }
}
