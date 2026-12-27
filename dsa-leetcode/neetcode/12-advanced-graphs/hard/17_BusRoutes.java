/*
Problem 17: Bus Routes  [Advanced Graphs | Hard]
LeetCode: 815 - https://leetcode.com/problems/bus-routes/

--- PROBLEM STATEMENT ---
You are given an array routes where routes[i] is the i-th bus route (a list of
stops the bus repeats forever in a cycle). Starting at bus stop 'source', you
want to reach 'target'. You may ride any bus and switch buses at shared stops.
Return the LEAST number of buses you must take to get from source to target, or
-1 if impossible. (You start at source not on a bus; boarding counts as taking
a bus.)
Constraints: 1 <= routes.length <= 500; sum of route lengths <= 1e5;
0 <= stop ids <= 1e6.

Worked Example:
  Input:  routes = [[1,2,7],[3,6,7]], source = 1, target = 6
  Output: 2
  (Take bus 0 from stop 1 to stop 7, then bus 1 from stop 7 to stop 6.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive model treats every STOP as a graph node and connects stops that share a
bus, then BFS over stops counting transfers. But "least number of buses" is not
the same as "fewest stop hops", and a single route can have many stops, so the
stop-graph can be huge and edges dense (a route of k stops creates O(k^2) edges).
This both miscounts buses and explodes in memory.

--- OPTIMAL (how I'd explain it in an interview) ---
Model BUSES as nodes, not stops. Build a map: stop -> list of buses that serve
it. Two buses are adjacent if they share any stop. BFS over buses: start by
boarding every bus that serves 'source' (level 1). Each BFS level = one more bus
taken. From a bus, expand to every other bus that shares a stop with it. The
first time we board a bus that serves 'target', return the current level. Mark
buses (and processed stops) as visited to avoid revisiting. Edge case: if source
== target, answer is 0 (no bus needed).
*/

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

class BusRoutes {

    public int numBusesToDestination(int[][] routes, int source, int target) {
        if (source == target) return 0;                 // already there, no bus

        int nBuses = routes.length;
        // Map each stop to the buses (route indices) that pass through it.
        Map<Integer, List<Integer>> stopToBuses = new HashMap<>();
        for (int bus = 0; bus < nBuses; bus++) {
            for (int stop : routes[bus]) {
                stopToBuses.computeIfAbsent(stop, k -> new ArrayList<>()).add(bus);
            }
        }

        if (!stopToBuses.containsKey(source) || !stopToBuses.containsKey(target)) return -1;

        // BFS over buses. Start by boarding all buses serving the source.
        Queue<Integer> queue = new ArrayDeque<>();
        boolean[] visitedBus = new boolean[nBuses];
        for (int bus : stopToBuses.get(source)) {
            queue.add(bus);
            visitedBus[bus] = true;
        }

        Set<Integer> visitedStop = new HashSet<>();
        visitedStop.add(source);

        int busesTaken = 1;                              // boarding the first set = 1 bus
        while (!queue.isEmpty()) {
            int size = queue.size();
            for (int i = 0; i < size; i++) {
                int bus = queue.poll();
                // Walk every stop on this bus's route.
                for (int stop : routes[bus]) {
                    if (stop == target) return busesTaken; // reached target on this bus
                    if (visitedStop.contains(stop)) continue;
                    visitedStop.add(stop);
                    // Transfer: board any unvisited bus that shares this stop.
                    for (int next : stopToBuses.get(stop)) {
                        if (!visitedBus[next]) {
                            visitedBus[next] = true;
                            queue.add(next);
                        }
                    }
                }
            }
            busesTaken++;                                // moving to next BFS layer = +1 bus
        }
        return -1;                                       // target unreachable
    }

    public static void main(String[] args) {
        BusRoutes s = new BusRoutes();
        System.out.println(s.numBusesToDestination(new int[][]{{1,2,7},{3,6,7}}, 1, 6)); // 2
        System.out.println(s.numBusesToDestination(new int[][]{{7,12},{4,5,15},{6},{15,19},
                {9,12,13}}, 15, 12)); // -1
        System.out.println(s.numBusesToDestination(new int[][]{{1,2,7}}, 1, 1)); // 0
    }
}

/* COMPLEXITY: Time O(sum of all route lengths), Space O(same).
   TIPS/GOTCHAS: Make BUSES the BFS nodes, not stops. source==target -> 0. Mark
   stops visited so each stop's bus-list is processed only once. */
