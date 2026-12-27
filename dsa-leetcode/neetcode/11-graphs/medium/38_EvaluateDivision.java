/*
Problem 38: Evaluate Division  [Graphs | Medium]
LeetCode: 399 - https://leetcode.com/problems/evaluate-division/

--- PROBLEM STATEMENT ---
You're given equations as variable pairs equations[i] = [A, B] with a value
values[i] meaning A / B = values[i]. Given a list of queries[j] = [C, D], return
the answer for C / D, or -1.0 if it cannot be determined (unknown variable or no
path). All values are positive; no division by zero.

Constraints:
- 1 <= equations.length <= 20, queries.length <= 20
- variables are strings of 1-5 lowercase letters
- 0.0 < values[i] <= 20.0

Example:
Input: equations = [["a","b"],["b","c"]], values = [2.0,3.0],
       queries = [["a","c"],["b","a"],["a","e"],["a","a"],["x","x"]]
Output: [6.0, 0.5, -1.0, 1.0, -1.0]
(a/c = a/b * b/c = 2*3 = 6; b/a = 1/2; e unknown; a/a = 1; x unknown.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Treat division facts as a lookup. A naive approach is, for each query, attempt to
chain known equations by trial substitution, but without structure this devolves
into uncontrolled search. Without modeling it as a graph you'd struggle to handle
transitive chains like a/b and b/c giving a/c, and you'd risk infinite loops on
cycles. So the unstructured approach is both messy and slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Model variables as nodes and each equation A/B=v as two weighted directed edges:
A->B with weight v and B->A with weight 1/v. Then a query C/D is just the product
of edge weights along any path from C to D; if C or D is unknown or no path
exists, the answer is -1.0. I run a DFS (or BFS) from C accumulating the product,
marking visited nodes to avoid cycles, and return the product when I reach D.
Building the graph is O(E); each query traversal is O(V+E). Union-Find with
weights is an alternative.
*/

import java.util.*;

class EvaluateDivision {

    public static double[] calcEquation(List<List<String>> equations,
                                        double[] values,
                                        List<List<String>> queries) {
        // Build weighted graph: node -> list of (neighbor, ratio node/neighbor).
        Map<String, Map<String, Double>> graph = new HashMap<>();
        for (int i = 0; i < equations.size(); i++) {
            String a = equations.get(i).get(0), b = equations.get(i).get(1);
            double v = values[i];
            graph.computeIfAbsent(a, k -> new HashMap<>()).put(b, v);     // a/b = v
            graph.computeIfAbsent(b, k -> new HashMap<>()).put(a, 1.0 / v); // b/a = 1/v
        }

        double[] ans = new double[queries.size()];
        for (int i = 0; i < queries.size(); i++) {
            String c = queries.get(i).get(0), d = queries.get(i).get(1);
            // Unknown variable -> -1; identical known variable -> 1.
            if (!graph.containsKey(c) || !graph.containsKey(d)) {
                ans[i] = -1.0;
            } else {
                ans[i] = dfs(graph, c, d, 1.0, new HashSet<>());
            }
        }
        return ans;
    }

    // Returns product of weights along a path c..d, or -1.0 if no path.
    private static double dfs(Map<String, Map<String, Double>> graph,
                              String cur, String target,
                              double acc, Set<String> visited) {
        if (cur.equals(target)) return acc;     // reached destination
        visited.add(cur);
        for (Map.Entry<String, Double> nb : graph.get(cur).entrySet()) {
            if (visited.contains(nb.getKey())) continue; // avoid cycles
            double res = dfs(graph, nb.getKey(), target, acc * nb.getValue(), visited);
            if (res != -1.0) return res;        // found a valid path
        }
        return -1.0;                            // dead end
    }

    public static void main(String[] args) {
        List<List<String>> eq = Arrays.asList(
            Arrays.asList("a","b"), Arrays.asList("b","c"));
        double[] vals = {2.0, 3.0};
        List<List<String>> q = Arrays.asList(
            Arrays.asList("a","c"), Arrays.asList("b","a"),
            Arrays.asList("a","e"), Arrays.asList("a","a"),
            Arrays.asList("x","x"));
        System.out.println(Arrays.toString(calcEquation(eq, vals, q)));
        // [6.0, 0.5, -1.0, 1.0, -1.0]
    }
}

/* COMPLEXITY: Time O(Q * (V + E)) for Q queries, Space O(V + E).
   TIPS/GOTCHAS: a/a must return 1.0 ONLY if a is a known variable; an unknown
   variable always returns -1.0 even for x/x. Add both directed edges (v and 1/v). */
