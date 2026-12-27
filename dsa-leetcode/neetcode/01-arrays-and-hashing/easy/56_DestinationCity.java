/*
Problem 56: Destination City  [Arrays & Hashing | Easy]
LeetCode: 1436 - https://leetcode.com/problems/destination-city/

--- PROBLEM STATEMENT ---
You are given an array `paths` where paths[i] = [cityAi, cityBi] means there is a direct
path going from cityAi to cityBi. Return the destination city: the city WITHOUT any
outgoing path to another city. It is guaranteed the graph of paths forms a line without
any loop, so there is exactly one such destination.

Constraints:
- 1 <= paths.length <= 100
- paths[i].length == 2
- City names are distinct, non-empty strings.

Example:
  Input:  paths = [["London","New York"],["New York","Lima"],["Lima","Sao Paulo"]]
  Output: "Sao Paulo"
  Explanation: London -> New York -> Lima -> Sao Paulo. "Sao Paulo" has no outgoing edge.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each city that appears as a destination (the B side), I could scan all paths to check
whether it ever appears as a source (the A side). The one B-city that never appears as a
source is the answer. That's a nested scan: O(n^2) time, O(1) extra space.

--- OPTIMAL (how I'd explain it in an interview) ---
The destination is the unique city that is never a starting point. So I collect all the
"from" cities (A side) into a hash set, then look through the "to" cities (B side) and
return the first one that is NOT in that set. One pass to build the set, one pass to find
the answer. O(n) time and O(n) space.
*/

import java.util.*;

class DestinationCity {

    static String destCity(List<List<String>> paths) {
        // Set of every city that has an OUTGOING edge (appears as a source).
        Set<String> sources = new HashSet<>();
        for (List<String> p : paths) sources.add(p.get(0));
        // The destination is a "to" city that is never a "from" city.
        for (List<String> p : paths) {
            if (!sources.contains(p.get(1))) return p.get(1);
        }
        return ""; // unreachable given the problem guarantees
    }

    public static void main(String[] args) {
        List<List<String>> paths = Arrays.asList(
            Arrays.asList("London", "New York"),
            Arrays.asList("New York", "Lima"),
            Arrays.asList("Lima", "Sao Paulo"));
        System.out.println(destCity(paths)); // Sao Paulo

        List<List<String>> p2 = Arrays.asList(
            Arrays.asList("B", "C"), Arrays.asList("D", "B"), Arrays.asList("C", "A"));
        System.out.println(destCity(p2)); // A
    }
}

/* COMPLEXITY: Time O(n), Space O(n).  TIPS/GOTCHAS: The graph is a guaranteed acyclic line,
   so exactly one city has no outgoing edge — just find the "to" city missing from sources. */
