/*
Problem 09: Number of Atoms  [Stack | Hard]
LeetCode: 726 - https://leetcode.com/problems/number-of-atoms/

--- PROBLEM STATEMENT ---
Given a chemical formula (string), return the count of each atom. An atom name starts with an
uppercase letter followed by zero or more lowercase letters (e.g. "H", "He", "Mg"). A name may
be followed by a count (>= 2; count of 1 is omitted). Formulas can be concatenated and grouped
in parentheses with a multiplier, e.g. "K4(ON(SO3)2)2". Return the formula string where atoms
appear in SORTED order, each followed by its count if greater than 1.
Constraints: 1 <= formula.length <= 1000. Formula is always valid.

Example:
  Input:  formula = "K4(ON(SO3)2)2"
  Output: "K4N2O14S4"
  Inner (SO3)2 = S2O6; ON(SO3)2 = O1 N1 S2 O6 = N1 O7 S2; times 2 = N2 O14 S4; plus K4.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You could recursively expand parentheses: repeatedly find an innermost "(...)number", expand its
contents number times into a flat atom list, and substitute back, then finally tally atoms. The
repeated string rewriting plus re-parsing makes this roughly O(n^2) or worse, and the bookkeeping
for nested groups via string substitution is error-prone. Functionally correct, but heavy.

--- OPTIMAL (how I'd explain it in an interview) ---
Single pass with a stack of count-maps, one per open parenthesis scope. Parse tokens: an atom
name (uppercase + lowercases) followed by an optional number adds to the current top map. On '('
push a fresh empty map (new scope). On ')' read the multiplier after it, pop the scope's map,
multiply every count by the multiplier, and merge it into the new top map. At the end the bottom
map holds totals; emit atoms in sorted (TreeMap) order with counts > 1 shown. O(n log k) where
k is the number of distinct atoms; effectively linear in the formula length.
*/

import java.util.Deque;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.TreeMap;

class NumberOfAtoms {

    public String countOfAtoms(String formula) {
        int n = formula.length();
        int i = 0;
        // Stack of scopes; each scope is a sorted map atom -> count. Start with the root scope.
        Deque<Map<String, Integer>> stack = new ArrayDeque<>();
        stack.push(new TreeMap<>());

        while (i < n) {
            char c = formula.charAt(i);

            if (c == '(') {
                stack.push(new TreeMap<>());        // open a new nested scope
                i++;
            } else if (c == ')') {
                i++;
                int mult = parseNumber(formula, i); // multiplier after ')'
                i = advancePastNumber(formula, i);
                Map<String, Integer> top = stack.pop();
                Map<String, Integer> parent = stack.peek();
                for (Map.Entry<String, Integer> e : top.entrySet()) {
                    parent.merge(e.getKey(), e.getValue() * mult, Integer::sum); // scale & merge up
                }
            } else {
                // Parse an atom name: uppercase then lowercase letters.
                int start = i;
                i++;
                while (i < n && Character.isLowerCase(formula.charAt(i))) i++;
                String name = formula.substring(start, i);
                int count = parseNumber(formula, i);  // optional count (default 1)
                i = advancePastNumber(formula, i);
                stack.peek().merge(name, count, Integer::sum);
            }
        }

        // Build the answer from the root scope in sorted order.
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : stack.peek().entrySet()) {
            sb.append(e.getKey());
            if (e.getValue() > 1) sb.append(e.getValue());
        }
        return sb.toString();
    }

    // Returns the number starting at index i, or 1 if there is no digit there.
    private int parseNumber(String s, int i) {
        if (i >= s.length() || !Character.isDigit(s.charAt(i))) return 1;
        int num = 0;
        while (i < s.length() && Character.isDigit(s.charAt(i))) {
            num = num * 10 + (s.charAt(i) - '0');
            i++;
        }
        return num;
    }

    // Returns the index just past any number starting at i.
    private int advancePastNumber(String s, int i) {
        while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
        return i;
    }

    public static void main(String[] args) {
        NumberOfAtoms s = new NumberOfAtoms();
        System.out.println(s.countOfAtoms("K4(ON(SO3)2)2")); // K4N2O14S4
        System.out.println(s.countOfAtoms("H2O"));           // H2O
        System.out.println(s.countOfAtoms("Mg(OH)2"));       // H2MgO2
    }
}

/* COMPLEXITY: Time O(n log k) (TreeMap merges), Space O(n) for nested scope maps.
   TIPS/GOTCHAS: Atom names = one uppercase + following lowercases; an absent count means 1. Using
   TreeMap per scope gives sorted output for free. Multiply the whole popped scope by the ')' factor
   before merging it into the parent. */
