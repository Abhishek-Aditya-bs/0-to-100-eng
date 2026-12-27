# 11. Advertisement

> **CSES 1142** · [Task page](https://cses.fi/problemset/task/1142)
> **Difficulty** ★★★★☆ · **Pattern** Monotonic stack, nearest smaller
> **LeetCode cousin** Largest Rectangle in Histogram (84)
> **Harness** FastIO required

---

## 1. The problem

A fence is made of `n` vertical boards standing side by side. Board `i`
has width `1` and height `kᵢ`. You want to nail up one **axis-aligned
rectangular** poster that lies entirely on wood. Print its largest
possible area.

**Input** — line 1: `n`. Line 2: `n` integers `k₁ … kₙ`.

**Output** — one integer, the maximum area.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `kᵢ` | `1 ≤ kᵢ ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input                Output
8                    10
4 1 5 3 3 2 4 1
```

The best poster is `2` tall and `5` wide, sitting on boards `3…7`
(heights `5 3 3 2 4`). Every one of those boards is at least `2` tall,
so the rectangle is fully supported: `2 × 5 = 10`.

---

## 2. What is really being asked

**Classification first.** The fence story is a disguise for **largest
rectangle in a histogram**, and the technique is the **monotonic
stack** — the same machinery as CSES *Nearest Smaller Values* in
[02 — Sorting and Searching](../02-Sorting-and-Searching/), and a
cousin of the window-minimum work in
[11 — Sliding Window Problems](../11-Sliding-Window-Problems/). It is
not a DP and not a geometry problem.

**The reduction that does all the work.** A poster spanning boards
`l … r` can be at most `min(k_l … k_r)` tall, so its area is
`(r − l + 1) · min(k_l … k_r)`. Now push that one step further: in the
**optimal** poster, some board inside the span has height exactly equal
to the poster's height — otherwise you could make the poster taller and
it would still fit.

**So every candidate answer is "pick a board, keep its height, spread
as wide as you can".** That turns an `O(n²)` search over intervals into
an `O(n)` search over boards: for each board `i`, find the widest span
in which `i` is a minimum. Those two boundaries are the nearest
strictly smaller board on the left and on the right, which is exactly
what a monotonic stack produces.

---

## 3. Brute force

**The honest first idea.** Try every interval, tracking the running
minimum so each interval costs `O(1)`.

**Cost.** Time `O(n²)`, space `O(1)`.

```
n = 2·10⁵  ⇒  n²/2 = 2·10¹⁰ intervals
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** even at one operation per interval the interval count
alone sinks you, so the answer must avoid enumerating intervals.

**The per-board expansion idea, and why it is not enough.** Walk out
from each board while neighbours stay at least as tall. Perfect on
random data, quadratic on the test that matters:

```
k = 5 5 5 5 … 5   (n equal boards)
each board expands across the whole fence  ⇒  n² steps
```

**The respectable `O(n log n)`.** Divide and conquer: find the minimum
of the range with a sparse table, take the full-width rectangle at that
height, then recurse left and right of it. That is a genuinely correct
`O(n log n)` and would pass — the stack is simply better and shorter.

---

## 4. Optimal approach

Draw the sample and look at the board that wins:

```
  i :  1  2  3  4  5  6  7  8
  k :  4  1  5  3  3  2  4  1

              █
        █     █           █
        █     █  █  █     █
        █     █  █  █  █  █
        █  █  █  █  █  █  █  █
       ────────────────────────
               └──────────┘
        board 6 has k = 2
        nearest strictly smaller on the LEFT  : board 2 (k = 1)
        nearest strictly smaller on the RIGHT : board 8 (k = 1)
        ⇒ it dominates boards 3…7 : width 5, area 2 × 5 = 10  ◀
```

Try the same for board 3 (`k = 5`): smaller neighbours immediately on
both sides, width `1`, area `5`. Board 4 (`k = 3`): spans `4…5`, area
`6`. Board 1 (`k = 4`): width `1`, area `4`. The maximum over all eight
boards is `10`, and it is the answer — no interval was ever enumerated.

**The algorithm in three steps.**

1. Sweep `i` from left to right keeping a stack of board indices whose
   heights are **strictly increasing** from bottom to top.
2. Before pushing `i`, pop every index whose height is `≥ kᵢ`. The
   board being popped has just met its nearest smaller-or-equal board
   on the right (position `i`), and after the pop the new stack top is
   its nearest strictly smaller board on the left. Its span is
   `(newTop + 1) … (i − 1)`, so the area is
   `height · (i − newTop − 1)`.
3. Run the loop to `i = n` with a sentinel height of `0`. Since every
   real height is `≥ 1`, that sentinel flushes the whole stack.

**Read it as:** each board is pushed once and popped once, and it is
popped at exactly the moment both of its boundaries are known.

- `newTop` — the stack top *after* the pop, i.e. the surviving index
  to the left; `0` boards left means the span starts at index `0`
- the pop test uses `≥`, not `>`; §7 explains why equal heights are
  still counted correctly

**Invariant.** At every moment the stack holds, bottom to top, the
indices of boards that are still candidates — each strictly shorter
than the one above it, and each one's left boundary is the index below
it in the stack.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] k = new int[n];
        for (int i = 0; i < n; i++) k[i] = io.nextInt();

        int[] st = new int[n + 1];   // stack of board indices
        int top = 0;
        long best = 0;

        for (int i = 0; i <= n; i++) {
            int h = (i == n) ? 0 : k[i];      // flushing sentinel
            while (top > 0 && k[st[top - 1]] >= h) {
                int height = k[st[--top]];
                int left = (top == 0) ? 0 : st[top - 1] + 1;
                long area = (long) height * (i - left);
                if (area > best) best = area;
            }
            st[top++] = i;
        }
        System.out.println(best);
    }

    // ------ input half of the harness, 00-Java-Toolkit.md §3 ------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;

        FastIO() { in = new DataInputStream(System.in); }

        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) return -1;
            }
            return buf[ptr++];
        }

        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
        }
    }
}
```

Note `st[top++] = i` also runs for `i = n`, writing into the `n + 1`-th
slot — which is why the stack array is sized `n + 1`.

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| All intervals | `O(n²)` | `O(1)` | ~200 s, TLE |
| Expand per board | `O(n²)` worst | `O(1)` | TLE on equal heights |
| Sparse table + D&C | `O(n log n)` | `O(n log n)` | AC, ~4× the memory |
| Monotonic stack | `O(n)` | `O(n)` | ~15 ms, AC |

The stack is `O(n)` **amortised**: the inner `while` can pop many
boards in one iteration, but every index is pushed once and popped
once, so the total pop count over the whole run is `n + 1`.

---

## 7. Gotchas

- **The area needs `long`.** `10⁹ × 2·10⁵ = 2·10¹⁴`, which is `10⁵`
  times past `int`. The heights stay `int`; only the product and the
  running best must widen. Trap 3 in 00-Java-Toolkit.md.
- **Equal heights are safe with `≥`.** Popping board `j` when an equal
  board `i` arrives computes a *short* width for `j` — but `j` is gone
  from the stack, so when `i` is finally popped its `left` reaches back
  past `j` and the full width is counted then. Test `5 5 5`: expect
  `15`.
- **The sentinel must be strictly below every real height.** `kᵢ ≥ 1`,
  so `0` works. If heights could be `0` the sentinel would have to be
  `−1`, or you flush the stack in a separate loop after the sweep.
- **`left` is `st[top-1] + 1`, not the popped index.** Using the popped
  index gives width `1` for every board and an answer equal to
  `max kᵢ` — a wrong answer that still looks plausible.
- **`n = 1`** must return `k₁`: the sentinel pops the single board with
  `left = 0`, `i = 1`, area `k₁ · 1`.
- **`Scanner` is fatal here.** `2·10⁵` tokens with the `O(n)` core
  means I/O is the entire runtime budget.

---

## 8. Interview angle

- This is LeetCode 84 word for word, so the bar is high: the
  interviewer expects the "every optimal rectangle is capped by some
  board's exact height" reduction stated before any code.
- **Expected follow-up:** "same question on a binary matrix" — that is
  LeetCode 85 (Maximal Rectangle). Build a histogram of consecutive
  `1`s per column, run this routine once per row, `O(rows · cols)`.
- **Second follow-up:** "prove the amortised `O(n)`." Each index enters
  the stack exactly once and leaves at most once, so the pops are
  bounded by the pushes regardless of how they clump.
- **Transfers to:** LeetCode 84, 85, 42 (Trapping Rain Water), 907
  (Sum of Subarray Minimums) — all the same nearest-smaller stack with
  a different aggregation.
