package com.fastasyncworldedit.pnx;

import org.powernukkitx.block.Block;
import org.powernukkitx.block.BlockUnknown;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Máscaras y patrones de //replace.
 *
 * <p>Máscara (de dónde): {@code stone}, {@code stone,dirt}, {@code *} (cualquier bloque que no sea aire),
 * y cualquiera de ellas con {@code !} delante para invertirla ({@code !air}, {@code !*}).</p>
 *
 * <p>Patrón (a qué): {@code dirt}, o varios bloques con porcentaje, p. ej. {@code 50%dirt,50%grass}.
 * Los bloques sin % se reparten el resto. Si los porcentajes no suman 100, se normalizan.</p>
 */
public final class Replace {

    private Replace() {
    }

    /** Qué bloques se reemplazan. Las celdas ilegibles nunca coinciden. */
    public static final class Mask {
        private final Set<String> ids;
        private final boolean any;
        private final boolean negate;

        Mask(Set<String> ids, boolean any, boolean negate) {
            this.ids = ids;
            this.any = any;
            this.negate = negate;
        }

        public boolean matches(Block block) {
            if (block == null || block instanceof BlockUnknown) {
                return false;
            }
            String id = block.getId();
            boolean hit = any ? !RegionEditor.AIR.equals(id) : ids.contains(id);
            return negate != hit;
        }
    }

    /** Con qué bloques se reemplaza, con su peso aleatorio. */
    public static final class BlockPattern {
        private final Block[] blocks;
        private final double[] cumulative;
        private final double total;

        BlockPattern(List<Block> blocks, List<Double> weights) {
            this.blocks = blocks.toArray(new Block[0]);
            this.cumulative = new double[weights.size()];
            double sum = 0;
            for (int i = 0; i < weights.size(); i++) {
                sum += weights.get(i);
                cumulative[i] = sum;
            }
            this.total = sum;
        }

        /** Elige un bloque según los pesos. */
        public Block pick() {
            if (blocks.length == 1) {
                return blocks[0];
            }
            double r = ThreadLocalRandom.current().nextDouble() * total;
            for (int i = 0; i < cumulative.length; i++) {
                if (r < cumulative[i]) {
                    return blocks[i];
                }
            }
            return blocks[blocks.length - 1];
        }
    }

    /** Máscara de una lista de ids canónicos ya validados. */
    public static Mask maskOf(Set<String> canonicalIds) {
        return new Mask(canonicalIds, false, false);
    }

    public static Mask parseMask(String spec) {
        String s = spec.trim();
        boolean negate = s.startsWith("!");
        if (negate) {
            s = s.substring(1).trim();
        }
        if (s.isEmpty()) {
            throw new IllegalArgumentException("La máscara de origen está vacía.");
        }
        if (s.equals("*")) {
            return new Mask(Set.of(), true, negate);
        }
        Set<String> ids = new HashSet<>();
        for (String part : s.split(",")) {
            String token = part.trim();
            String id = RegionEditor.canonicalId(token);
            if (id == null) {
                throw new IllegalArgumentException("Bloque desconocido para PNX: " + token);
            }
            ids.add(id);
        }
        return new Mask(ids, false, negate);
    }

    public static BlockPattern parsePattern(String spec) {
        String[] tokens = spec.split(",", -1);
        int n = tokens.length;
        String[] ids = new String[n];
        double[] pct = new double[n];
        double specifiedSum = 0;
        int unspecified = 0;
        for (int i = 0; i < n; i++) {
            String token = tokens[i].trim();
            int pos = token.indexOf('%');
            if (pos >= 0) {
                double value;
                try {
                    value = Double.parseDouble(token.substring(0, pos).trim());
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("Porcentaje inválido: " + token);
                }
                if (value <= 0) {
                    throw new IllegalArgumentException("El porcentaje debe ser mayor que 0: " + token);
                }
                pct[i] = value;
                ids[i] = token.substring(pos + 1).trim();
                specifiedSum += value;
            } else {
                pct[i] = -1;
                ids[i] = token;
                unspecified++;
            }
            if (ids[i].isEmpty()) {
                throw new IllegalArgumentException("El patrón tiene un bloque vacío.");
            }
        }
        if (specifiedSum > 100.0 + 1e-9) {
            throw new IllegalArgumentException("Los porcentajes suman más de 100%.");
        }
        double remainingEach = unspecified > 0 ? (100.0 - specifiedSum) / unspecified : 0;
        if (unspecified > 0 && remainingEach <= 0) {
            throw new IllegalArgumentException("No queda porcentaje para los bloques sin %.");
        }
        List<Block> blocks = new ArrayList<>();
        List<Double> weights = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Block block = RegionEditor.resolve(ids[i]);
            if (block == null) {
                throw new IllegalArgumentException("Bloque desconocido para PNX: " + ids[i]);
            }
            blocks.add(block);
            weights.add(pct[i] < 0 ? remainingEach : pct[i]);
        }
        return new BlockPattern(blocks, weights);
    }
}
