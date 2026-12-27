# 08. Maximum Subarray Sum

> **CSES 1643** · [Task page](https://cses.fi/problemset/task/1643)
> **Difficulty** ★★☆☆☆ · **Pattern** Kadane / prefix-min scan
> **LeetCode cousin** Maximum Subarray — LC 53
> **Harness** FastIO required

## 1. The problem

You are given an array of `n` integers, which may be negative. Find
the largest sum obtainable from a **contiguous, non-empty** subarray.
Contiguous means one unbroken run of positions; non-empty means you
must take at least one element, even if every element is negative.

**Input.** Line 1: the integer `n`. Line 2: `n` integers
`x₁ x₂ … xₙ`, the array values.

**Output.** One integer: the maximum subarray sum.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2 · 10⁵` |
| `xᵢ` | `-10⁹ ≤ xᵢ ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
8
-1 3 -2 5 3 -5 2 2

Output:
9
```

The window `[3, -2, 5, 3]` (positions 2–5) sums to `9`. Extending it
left costs `-1`, extending it right costs `-5`, and no other window
beats it — so `9` is the answer.

## 2. What is really being asked

**Strip the array story away and it is a decision at each index.**
Walking left to right, when you stand on element `xᵢ` there are only
two kinds of best-window-ending-here: either it continues the best
window ending at `i-1`, or it starts fresh at `i`. Nothing else is
possible, because a window ending at `i` either includes `i-1` or does
not. That is the whole problem.

**Equivalently: this is buy-low-sell-high in a costume.** Let `P` be
the prefix-sum array. The sum of the window `(i, j]` is `P[j] - P[i]`,
so maximising the window sum is maximising `P[j]` minus the smallest
earlier prefix. If you have solved LC 121 (Best Time to Buy and Sell
Stock), you have already written this algorithm — prices are prefix
sums and profit is window sum.

**The transferable name is Kadane.** It is the canonical one-pass DP
where the state is "best answer *ending exactly here*" rather than
"best answer so far". That reframing — anchoring the subproblem to an
endpoint — is the move that unlocks a whole family of array problems,
and it is what an interviewer is actually testing.

## 3. Brute force

**The honest first idea.** Try every window. Fix the left end `i`,
sweep the right end `j` rightward keeping a running sum, and track the
maximum seen. That is the `O(n²)` version; the truly naive `O(n³)`
recomputes each window sum from scratch, which you should mention only
to dismiss.

**Cost.** Time `O(n²)`, space `O(1)`.

```
n = 2·10⁵  ⇒  n²/2 = 2·10¹⁰ window extensions
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

It is also not close: you are over budget by more than two orders of
magnitude, so no constant-factor trick inside the inner loop rescues
it. The array has to be solved in one pass.

## 4. Optimal approach

**The recurrence.** Define `cur[i]` = the maximum sum of a window that
**ends exactly at index `i`**. Then

```
cur[i] = max( xᵢ , cur[i-1] + xᵢ )
answer = max over all i of cur[i]
```

**Read it as:** the best window ending at `i` either restarts at `i`,
or glues `xᵢ` onto the best window ending one step earlier — whichever
is bigger. The answer is the largest of those per-endpoint bests.

- `cur[i]` — best sum among windows whose right edge is `i`
- `xᵢ` — the value at index `i`

Only `cur[i-1]` is ever needed, so the array collapses to one `long`.

**Trace on the sample** — `-1 3 -2 5 3 -5 2 2`:

```
┌─────┬──────┬───────────────────┬──────┬──────┐
│  i  │  xᵢ  │ restart vs extend │ cur  │ best │
├─────┼──────┼───────────────────┼──────┼──────┤
│  0  │  -1  │ max(-1,  −)       │  -1  │  -1  │
│  1  │   3  │ max( 3, -1+3= 2)  │   3  │   3  │
│  2  │  -2  │ max(-2,  3-2= 1)  │   1  │   3  │
│  3  │   5  │ max( 5,  1+5= 6)  │   6  │   6  │
│  4  │   3  │ max( 3,  6+3= 9)  │   9  │   9  │
│  5  │  -5  │ max(-5,  9-5= 4)  │   4  │   9  │
│  6  │   2  │ max( 2,  4+2= 6)  │   6  │   9  │
│  7  │   2  │ max( 2,  6+2= 8)  │   8  │   9  │
└─────┴──────┴───────────────────┴──────┴──────┘
```

At `i = 5` the running window is still worth keeping (`4 > -5`), so it
is not dropped — Kadane restarts only when the carried prefix is
strictly harmful, i.e. when `cur[i-1] < 0`.

**The steps.**

1. Set `cur = 0` and `best = -∞` (not `0` — the answer may be
   negative).
2. For each `x`: `cur = max(x, cur + x)`.
3. `best = max(best, cur)`.
4. Print `best` after the single pass.

**Invariant.** After processing index `i`, `cur` is the maximum sum of
any window ending at `i`, and `best` is the maximum sum of any window
ending at or before `i`. At `i = n-1` the second clause is the answer.

**The prefix-sum view, for completeness.** Keep `run` = prefix sum and
`lo` = the smallest prefix sum seen strictly earlier; then
`best = max(best, run - lo)`. On the sample the prefixes are
`0 -1 2 0 5 8 3 5 7`, the running minimum is `-1` from index 1 onward,
and `8 - (-1) = 9`. Same algorithm, different bookkeeping — use
whichever you can re-derive under pressure.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        long best = Long.MIN_VALUE;  // non-empty: never seed with 0
        long cur = 0;
        for (int i = 0; i < n; i++) {
            long x = io.nextInt();
            cur = Math.max(x, cur + x);  // restart, or extend
            best = Math.max(best, cur);
        }
        io.println(best);
        io.flush();
    }

    // ---------- reusable harness ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder();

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
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

`cur` and `best` are `long` because a run of `2·10⁵` values at `10⁹`
sums to `2·10¹⁴` — about `10⁵` times past `int`.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| All windows, recompute | `O(n³)` | `O(1)` | Dies at n ≈ 500 |
| All windows, running sum | `O(n²)` | `O(1)` | ~200 s — TLE |
| Kadane one pass | `O(n)` | `O(1)` | Accepted, ~2·10⁵ ops |

## 7. Gotchas

- **`best = 0` is the classic wrong answer.** The window must be
  non-empty, so on an all-negative array like `-3 -1 -7` the answer is
  `-1`, not `0`. Seed `best` with `Long.MIN_VALUE` (or with `x₀`).
- **`int` overflow.** `2·10⁵ × 10⁹ = 2·10¹⁴`. Declaring `cur` as `int`
  gives a wrapped, plausible-looking wrong answer on the big tests and
  passes every small one you hand-check.
- **`cur` seeded at `0` is fine, `best` seeded at `0` is not.** The
  `max(x, cur + x)` form makes index 0 self-correcting because
  `max(x₀, 0 + x₀) = x₀`; the bug only ever lives in `best`.
- **`Long.MIN_VALUE + x` would overflow** if you wrote
  `cur = Math.max(x, best + x)` by mistake. Keep `cur` and `best` as
  separate variables with separate jobs.
- **Reading with `Scanner`** at `n = 2·10⁵` costs roughly a second on
  its own — trap 1 in `00-Java-Toolkit.md`. Use the byte reader.

## 8. Interview angle

- **What is probed:** the endpoint-anchored DP state. Candidates who
  flounder define `dp[i]` as "best answer in the first `i` elements",
  which is true but gives no recurrence. "Best window *ending at* `i`"
  is the entire insight, and it generalises to LC 152 (max product
  subarray), LC 918 (circular subarray), and every "best window ending
here" variant.
- **The follow-up, almost always:** "return the indices, not just the
  sum." Track `start` — reset it to `i` whenever you take the restart
  branch — and record `(start, i)` whenever `best` improves. One extra
  branch, no extra pass.
- **The second follow-up:** "what if the array is circular?" Answer is
  `max(kadaneMax, total - kadaneMin)`, with the all-negative case
  handled specially because `total - kadaneMin` would return an empty
  window.
- **Transfers to:** LC 53, LC 121 (same algorithm on prices), LC 152,
  LC 560 (prefix sum + hash map when you want a *target* sum instead
  of a maximum).
