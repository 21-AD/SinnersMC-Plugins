package dev.sinnernpc;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class NpcGuideGraph {
    private NpcGuideGraph() {
    }

    static void validate(List<NpcDefinition.Waypoint> points) {
        for (int i = 0; i < points.size(); i++) {
            List<Integer> links = points.get(i).links();
            Set<Integer> unique = new HashSet<>();
            for (int target : links) {
                if (target < 0 || target >= points.size() || target == i || !unique.add(target)
                        || !points.get(target).links().contains(i)) {
                    throw new IllegalArgumentException("invalid guided waypoint link");
                }
            }
        }
    }

    static List<NpcDefinition.Waypoint> link(List<NpcDefinition.Waypoint> points, int first, int second,
                                             boolean connected) {
        if (first < 0 || second < 0 || first >= points.size() || second >= points.size() || first == second) {
            throw new IllegalArgumentException("invalid guided waypoint indices");
        }
        List<NpcDefinition.Waypoint> updated = new ArrayList<>(points);
        for (int[] pair : List.of(new int[] {first, second}, new int[] {second, first})) {
            List<Integer> links = new ArrayList<>(updated.get(pair[0]).links());
            links.remove(Integer.valueOf(pair[1]));
            if (connected) {
                links.add(pair[1]);
                Collections.sort(links);
            }
            updated.set(pair[0], updated.get(pair[0]).withLinks(links));
        }
        return List.copyOf(updated);
    }

    static List<NpcDefinition.Waypoint> remove(List<NpcDefinition.Waypoint> points, int index) {
        List<NpcDefinition.Waypoint> updated = new ArrayList<>();
        for (int i = 0; i < points.size(); i++) {
            if (i == index) {
                continue;
            }
            List<Integer> links = points.get(i).links().stream()
                    .filter(link -> link != index)
                    .map(link -> link > index ? link - 1 : link).toList();
            updated.add(points.get(i).withLinks(links));
        }
        return List.copyOf(updated);
    }

    static List<Integer> path(List<NpcDefinition.Waypoint> points, int from, int to) {
        int[] previous = new int[points.size()];
        java.util.Arrays.fill(previous, -1);
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        queue.add(from);
        previous[from] = from;
        while (!queue.isEmpty() && previous[to] == -1) {
            int current = queue.removeFirst();
            for (int next : points.get(current).links()) {
                if (previous[next] == -1) {
                    previous[next] = current;
                    queue.addLast(next);
                }
            }
        }
        if (previous[to] == -1) {
            return List.of();
        }
        List<Integer> result = new ArrayList<>();
        for (int current = to; current != from; current = previous[current]) {
            result.add(current);
        }
        result.add(from);
        Collections.reverse(result);
        return List.copyOf(result);
    }
}
