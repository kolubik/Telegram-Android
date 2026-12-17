package com.radolyn.ayugram.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class AyuStoragePlanTest {

    private static final long MB = 1024L * 1024L;

    private static AyuStoragePlan.Entry e(String name, long mb, long minutesOld) {
        return new AyuStoragePlan.Entry("/saved/" + name, mb * MB, 1_000_000_000L - minutesOld * 60_000L);
    }

    private static List<String> paths(List<AyuStoragePlan.Entry> entries) {
        final List<String> out = new ArrayList<>();
        for (AyuStoragePlan.Entry entry : entries) {
            out.add(entry.path);
        }
        return out;
    }

    @Test
    public void removesNothingUnderTheLimit() {
        final List<AyuStoragePlan.Entry> files = Arrays.asList(e("a", 100, 10), e("b", 100, 5));
        assertTrue(AyuStoragePlan.filesToRemove(files, 500 * MB).isEmpty());
        assertEquals(200 * MB, AyuStoragePlan.totalBytes(files));
    }

    @Test
    public void removesTheOldestUntilItFits() {
        final List<AyuStoragePlan.Entry> files = Arrays.asList(
                e("newest", 100, 1), e("oldest", 100, 100), e("middle", 100, 50));
        final List<String> doomed = paths(AyuStoragePlan.filesToRemove(files, 150 * MB));
        assertEquals(Arrays.asList("/saved/oldest", "/saved/middle"), doomed);
    }

    @Test
    public void aLimitOfZeroMeansNoLimit() {
        final List<AyuStoragePlan.Entry> files = Arrays.asList(e("a", 5000, 10));
        assertTrue(AyuStoragePlan.filesToRemove(files, 0).isEmpty());
        assertTrue(AyuStoragePlan.filesToRemove(files, -1).isEmpty());
    }

    @Test
    public void equalAgesAreOrderedByPathSoTheResultIsStable() {
        final List<AyuStoragePlan.Entry> files = Arrays.asList(e("b", 100, 7), e("a", 100, 7), e("c", 100, 1));
        assertEquals(Arrays.asList("/saved/a", "/saved/b"), paths(AyuStoragePlan.filesToRemove(files, 100 * MB)));
    }

    @Test
    public void orphansAreTheFilesNobodyPointsAt() {
        final List<AyuStoragePlan.Entry> files = Arrays.asList(e("kept", 1, 1), e("stray", 1, 1));
        final List<String> orphans = paths(AyuStoragePlan.orphans(files, Arrays.asList("/saved/kept", "/cache/elsewhere")));
        assertEquals(Arrays.asList("/saved/stray"), orphans);
        assertTrue(AyuStoragePlan.orphans(files, null).size() == 2);
    }

    @Test
    public void formatsSizesAPersonCanRead() {
        assertEquals("512 B", AyuStoragePlan.formatSize(512));
        assertEquals("1.0 KB", AyuStoragePlan.formatSize(1024));
        assertEquals("1.5 MB", AyuStoragePlan.formatSize(1024 * 1024 * 3 / 2));
        assertEquals("2.0 GB", AyuStoragePlan.formatSize(2L * 1024 * 1024 * 1024));
        assertEquals("730 MB", AyuStoragePlan.formatSize(730L * 1024 * 1024));
    }

    @Test
    public void retentionCutoffIsZeroWhenKeptForever() {
        assertEquals(0, AyuStoragePlan.retentionCutoff(1_800_000_000, 0));
        assertEquals(0, AyuStoragePlan.retentionCutoff(1_800_000_000, -3));
    }

    @Test
    public void retentionCutoffGoesBackWholeDays() {
        assertEquals(1_800_000_000 - 30 * 86_400, AyuStoragePlan.retentionCutoff(1_800_000_000, 30));
        assertEquals("never before the epoch", 1, AyuStoragePlan.retentionCutoff(1000, 365));
    }
}
