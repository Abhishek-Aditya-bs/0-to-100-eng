/*
Problem 01: Reconstruct Itinerary  [Advanced Graphs | Hard]
LeetCode: 332 - https://leetcode.com/problems/reconstruct-itinerary/

--- PROBLEM STATEMENT ---
You are given a list of airline tickets where tickets[i] = [from, to] represents
the departure and arrival airports of one flight. Reconstruct the itinerary in
order and return it. All tickets belong to a man who departs from "JFK", so the
itinerary must begin with "JFK". If there are multiple valid itineraries, you must
return the one with the smallest lexical order when read as a single string.
You may assume all tickets form at least one valid itinerary and you must use all
the tickets exactly once.
Constraints: 1 <= tickets.length <= 300; airport codes are 3 uppercase letters.
Example:
  Input:  tickets = [["MUC","LHR"],["JFK","MUC"],["SFO","SJC"],["LHR","SFO"]]
  Output: ["JFK","MUC","LHR","SFO","SJC"]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Treat it as finding an Eulerian path that uses every edge exactly once starting at
JFK. The naive approach is full backtracking: try each unused ticket from the
current airport (in lexical order), recurse, and undo if we get stuck before using
all tickets. This works because the problem guarantees a valid itinerary, but the
branching can be expensive: worst case O(E!) trying many permutations of tickets,
with O(E) space for recursion.

--- OPTIMAL (how I'd explain it in an interview) ---
This is an Eulerian path problem. The key insight is Hierholzer's algorithm: build
an adjacency list of destinations from each airport sorted lexically (a min-heap or
sorted list consumed front-to-back). Do a DFS where, before adding the current node
to the result, we greedily exhaust its smallest-lexical outgoing edges. We append a
node to the answer only when it has no more outgoing edges (dead end), then reverse
the result. This visits each edge once: O(E log E) for sorting, O(E) traversal.
*/

import java.util.*;

class ReconstructItinerary {

    public List<String> findItinerary(List<List<String>> tickets) {
        // Map each airport to a min-heap of its destinations (lexical order).
        Map<String, PriorityQueue<String>> graph = new HashMap<>();
        for (List<String> t : tickets) {
            graph.computeIfAbsent(t.get(0), k -> new PriorityQueue<>()).add(t.get(1));
        }

        LinkedList<String> route = new LinkedList<>(); // result built in reverse
        dfs("JFK", graph, route);
        return route;
    }

    private void dfs(String airport, Map<String, PriorityQueue<String>> graph, LinkedList<String> route) {
        PriorityQueue<String> dests = graph.get(airport);
        // Greedily fly out to the smallest-lexical destination until none remain.
        while (dests != null && !dests.isEmpty()) {
            String next = dests.poll(); // consume this ticket (each used once)
            dfs(next, graph, route);
        }
        // Dead end reached: prepend airport (Hierholzer => reverse post-order).
        route.addFirst(airport);
    }

    public static void main(String[] args) {
        ReconstructItinerary sol = new ReconstructItinerary();

        List<List<String>> t1 = Arrays.asList(
            Arrays.asList("MUC", "LHR"), Arrays.asList("JFK", "MUC"),
            Arrays.asList("SFO", "SJC"), Arrays.asList("LHR", "SFO"));
        System.out.println(sol.findItinerary(t1)); // [JFK, MUC, LHR, SFO, SJC]

        List<List<String>> t2 = Arrays.asList(
            Arrays.asList("JFK", "SFO"), Arrays.asList("JFK", "ATL"),
            Arrays.asList("SFO", "ATL"), Arrays.asList("ATL", "JFK"),
            Arrays.asList("ATL", "SFO"));
        System.out.println(sol.findItinerary(t2)); // [JFK, ATL, JFK, SFO, ATL, SFO]
    }
}

/* COMPLEXITY: Time O(E log E), Space O(E). TIPS/GOTCHAS: This is an Eulerian path
   (use every EDGE once, not every node); append on the way back and reverse, and
   consume each destination from the heap so a ticket is never reused. */
