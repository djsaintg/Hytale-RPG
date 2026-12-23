package dev.hytalerpg.hytale;

import java.util.List;
import org.joml.Vector3i;

/**
 * A rentable room at the capital inn, in absolute world coordinates (2026-12-20). {@code tier} is "copper",
 * "silver" or "gold"; {@code doors} lists every block of the room's door (both halves of the two-block door);
 * bedX/Y/Z is the standing spot beside the bed (feet), for the respawn point. Built from
 * {@link dev.hytalerpg.core.CapitalPlan#INN_ROOMS} by {@link RpgPlugin#innRooms()}.
 */
public record InnRoom(String id, String tier, List<Vector3i> doors, double bedX, double bedY, double bedZ) {}
