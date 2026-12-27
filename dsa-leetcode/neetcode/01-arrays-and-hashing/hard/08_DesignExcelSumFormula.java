/*
Problem 08: Design Excel Sum Formula  [Arrays & Hashing | Hard]
LeetCode: 631 - https://leetcode.com/problems/design-excel-sum-formula/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Design a mini spreadsheet supporting cell values and live SUM formulas:
  Excel(int height, char width)   - build a height x width sheet of zeros. Rows are
                                     [1..height], columns ['A'..width].
  void set(int row, char col, int val)
                                  - set a cell to a literal value, removing any
                                    formula it had; dependents must reflect the change.
  int  get(int row, char col)     - return the current value of a cell.
  int  sum(int row, char col, String[] numbers)
                                  - set the cell to a SUM formula over the given cell
                                    references / ranges, store the formula (so later
                                    edits to its inputs re-propagate), and return the
                                    computed value.
numbers entries are either a single cell "ColRow" (e.g. "F7") or a rectangular range
"ColRow1:ColRow2". No circular references occur.

Example:
  Excel(3,'C'); set(1,'A',2); sum(3,'C', ["A1","A1:B2"]) -> returns 4
  (token "A1" contributes A1 = 2, and the range "A1:B2" contributes A1+A2+B1+B2 =
   2+0+0+0 = 2; A1 is counted in BOTH tokens, so the total is 4)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Store either a raw value or a formula per cell. On every get(), recursively evaluate
the formula by reading each referenced cell, which itself may be a formula, walking
the whole dependency tree each time. This is correct but get() can be exponential if
many formulas overlap and re-evaluate the same sub-cells repeatedly. set() is cheap
but reads pay the full cost over and over.

--- OPTIMAL (how I'd explain it in an interview) ---
Treat the sheet as a DAG: each formula cell depends on the cells it references.
Cache every cell's numeric value. On set(), overwrite the cell's value and clear any
formula it had, then propagate the change to all cells that (transitively) depend on
it, recomputing each from its stored formula. On sum(), expand ranges into a flat
list of contributing cells (a range "A1:B2" expands to A1,A2,B1,B2 — and a reference
may repeat, so we count multiplicities), store that formula, compute the value, then
propagate. Because there are no cycles, propagation via DFS over dependents
terminates. Each operation costs O(cells touched in the affected subgraph).
*/

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

class DesignExcelSumFormula {

    // The Excel class implementing the required API.
    static class Excel {
        private final int[][] mat;                 // current numeric value of each cell
        // For a formula cell, dependencies maps "referenced cell key" -> multiplicity
        // (how many times that cell contributes to this cell's sum).
        private final Map<Integer, Map<Integer, Integer>> formula;

        public Excel(int height, char width) {
            int cols = width - 'A' + 1;
            mat = new int[height + 1][cols];       // row index 1..height; col 0.. cols-1
            formula = new HashMap<>();
        }

        // Encode (row, col) into a single int key: row * 100 + colIndex (cols < 26 always).
        private int key(int row, char col) {
            return row * 100 + (col - 'A');
        }
        private int rowOf(int k) { return k / 100; }
        private int colOf(int k) { return k % 100; }

        public void set(int row, char column, int val) {
            int k = key(row, column);
            formula.remove(k);                     // a literal value clears any formula
            mat[row][column - 'A'] = val;
            // Anything depending on this cell must be recomputed.
            propagate(k);
        }

        public int get(int row, char column) {
            return mat[row][column - 'A'];         // values are kept up to date eagerly
        }

        public int sum(int row, char column, String[] numbers) {
            int k = key(row, column);
            // Build the multiset of contributing cells.
            Map<Integer, Integer> deps = parse(numbers);
            formula.put(k, deps);
            // Compute and store the value, then push changes to dependents.
            mat[row][column - 'A'] = evaluate(deps);
            propagate(k);
            return mat[row][column - 'A'];
        }

        // Expand the numbers list into cell -> count contributions.
        private Map<Integer, Integer> parse(String[] numbers) {
            Map<Integer, Integer> deps = new HashMap<>();
            for (String token : numbers) {
                if (token.contains(":")) {
                    String[] parts = token.split(":");
                    int[] a = parseCell(parts[0]);  // {row, colIndex}
                    int[] b = parseCell(parts[1]);
                    for (int r = a[0]; r <= b[0]; r++) {
                        for (int c = a[1]; c <= b[1]; c++) {
                            int kk = r * 100 + c;
                            deps.merge(kk, 1, Integer::sum);
                        }
                    }
                } else {
                    int[] a = parseCell(token);
                    int kk = a[0] * 100 + a[1];
                    deps.merge(kk, 1, Integer::sum);
                }
            }
            return deps;
        }

        // "A1" -> {row=1, colIndex=0}. Column is a single letter, row is the rest.
        private int[] parseCell(String s) {
            char col = s.charAt(0);
            int row = Integer.parseInt(s.substring(1));
            return new int[]{row, col - 'A'};
        }

        // Sum the current values of all contributing cells (honoring multiplicity).
        private int evaluate(Map<Integer, Integer> deps) {
            int total = 0;
            for (Map.Entry<Integer, Integer> e : deps.entrySet()) {
                int k = e.getKey();
                total += mat[rowOf(k)][colOf(k)] * e.getValue();
            }
            return total;
        }

        // Recompute every formula cell that (transitively) depends on changedKey.
        // No cycles are guaranteed, so a simple DFS over dependents terminates.
        private void propagate(int changedKey) {
            for (Map.Entry<Integer, Map<Integer, Integer>> entry : formula.entrySet()) {
                int cellKey = entry.getKey();
                if (entry.getValue().containsKey(changedKey)) {
                    int newVal = evaluate(entry.getValue());
                    int r = rowOf(cellKey), c = colOf(cellKey);
                    if (mat[r][c] != newVal) {     // only cascade when something changed
                        mat[r][c] = newVal;
                        propagate(cellKey);        // its own dependents may need updating
                    }
                }
            }
        }
    }

    public static void main(String[] args) {
        Excel excel = new Excel(3, 'C');
        excel.set(1, 'A', 2);
        System.out.println("sum(3,C,[A1,A1:B2]) = " + excel.sum(3, 'C', new String[]{"A1", "A1:B2"})); // 4
        System.out.println("get(3,C) = " + excel.get(3, 'C')); // 4

        // Now change a contributing cell; the formula cell must auto-update.
        excel.set(2, 'B', 2); // B2 is inside range A1:B2 -> 3,C recomputes to 4+2 = 6
        System.out.println("after set(2,B,2), get(3,C) = " + excel.get(3, 'C')); // 6
    }
}

/* COMPLEXITY: set/sum/get touch the affected dependency subgraph; sum also expands ranges
   in O(range area). Space O(cells + total formula references).
   TIPS/GOTCHAS: A range like "A1:B2" can reference the same cell multiple times across
   tokens, so track multiplicities, not just membership. set() must CLEAR the old formula
   before writing a literal, and every set/sum must re-propagate to dependents. */
