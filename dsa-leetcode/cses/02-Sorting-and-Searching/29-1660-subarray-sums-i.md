# 29. Subarray Sums I

> **CSES 1660** · [Task page](https://cses.fi/problemset/task/1660)
> **Difficulty** ★★☆☆☆ · **Pattern** Two-pointer window, positive values
> **LeetCode cousin** Minimum Size Subarray Sum (LC 209) — same
> monotone window; LC 560 is the negatives-allowed sequel
> **Harness** FastIO required

---

## 1. The problem

You are given an array of `n` **positive** integers. Count how many
contiguous subarrays have elements summing to exactly `x`.

**Input.** First line: `n` and `x`. Second line: the `n` values
`a₁ … aₙ`.

**Output.** One integer — the number of such subarrays.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `x`, `aᵢ` | `1 ≤ x, aᵢ ≤ 10⁹` — all **strictly positive** |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
5 7
2 4 1 2 7

Output
3
```

The three windows are `[2,4,1]`, `[4,1,2]` and `[7]`. Note `[1,2,7]`
sums to `10` and `[2,7]` to `9` — nothing else lands on `7`.

---

## 2. What is really being asked

**The word "positive" is the whole problem.** Every constraint line in
CP is load-bearing, and `1 ≤ aᵢ` is the one that decides the
algorithm here. It means the prefix-sum sequence
`P₀ < P₁ < P₂ < … < Pₙ` is **strictly increasing**.

**Monotone means two pointers.** Slide the right end forward and the
running sum only grows; the only way back down is to shrink from the
left, and the left pointer that worked for the previous right end is
never too far right for this one. So it moves forward only — `O(n)`
total motion across the whole scan.

**Equivalently, in prefix-sum language.** You want pairs `i < j` with
`Pⱼ − Pᵢ = x`. Because `P` is strictly increasing, for each `j` there
is **at most one** `i` that works, and that `i` is non-decreasing in
`j`. A hash map would find it too — but it would be finding something
a pointer already knows. Drop positivity and `P` stops being monotone,
the pointer breaks, and only the hash map survives: that is problem 30
in this folder. Know which of the two you are looking at.

---

## 3. Brute force

**Said out loud in an interview.** "For every start index `i`, walk
forward accumulating a running sum until it reaches or passes `x`, and
count a hit when it lands exactly. Reset and repeat from `i + 1`."

That is honest, it is correct, and it is the right opening sentence —
but it re-walks the same suffix `n` times.

**Cost.** Time `O(n²)`, space `O(1)`.

```
n = 2·10⁵  ⇒  n²/2 = 2·10¹⁰ additions
Java ≈ 10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** twenty billion additions need about two hundred
seconds, two hundred times the budget.

- `n²/2` — the inner loop averages `n/2` steps per start index
- `10⁸ ops/s` — the toolkit's Java budget for array-only loops

The half-fix: prefix sums, then binary-search each `Pⱼ − x`.
`O(n log n)`, passes — but more code than the pointer, and it leans on
the same monotonicity to be correct at all.

---

## 4. Optimal approach

Keep a window `[lo, hi]` and its sum. Extend `hi` by one; if the sum
overshoots `x`, retract `lo` until it does not; then test for equality.

```
 a =  2   4   1   2   7      x = 7
      ─────────────────
 hi=0 [2]                    sum=2   <7  no move
 hi=1 [2  4]                 sum=6   <7
 hi=2 [2  4  1]              sum=7   ==  HIT 1
 hi=3 [2  4  1  2]           sum=9   >7 → drop a[0]=2
          [4  1  2]          sum=7   ==  HIT 2
 hi=4     [4  1  2  7]       sum=14  >7 → drop a[1]=4
             [1  2  7]       sum=10  >7 → drop a[2]=1
                [2  7]       sum=9   >7 → drop a[3]=2
                   [7]       sum=7   ==  HIT 3
                                          answer = 3
```

Notice `lo` only ever moves right: `0 → 1 → 4`. Total pointer motion
across the whole run is `n` steps for `hi` plus at most `n` for `lo`.

**The steps.**

1. `lo = 0`, `sum = 0`, `count = 0`.
2. For `hi = 0 … n−1`: `sum += a[hi]`.
3. While `sum > x`: `sum -= a[lo]`, `lo++`.
   This terminates because every `aᵢ ≥ 1`, so each step strictly
   decreases `sum`, and an empty window has `sum = 0 ≤ x`.
4. If `sum == x`, increment `count`.
5. Print `count`.

**Invariant.** At the top of each iteration, `sum` is exactly the sum
of `a[lo … hi]`, and `lo` is the **smallest** index for which that sum
is `≤ x`. So if any window ending at `hi` sums to `x`, it is this one
— which is why one equality test per `hi` counts every subarray
exactly once.

**Why no window is missed.** If `a[l … hi] = x` for some `l > lo`,
then `a[lo … hi]` is `x` plus a positive prefix, so `sum > x` —
contradicting the invariant. And `l < lo` is impossible, since `lo`
only advanced while the sum was already too big.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        long x = io.nextLong();      // x up to 1e9, long is free
        int[] a = new int[n];
        for (int i = 0; i < n; i++) a[i] = io.nextInt();

        long sum = 0;                // up to 2e14 — must be long
        int lo = 0, count = 0;
        for (int hi = 0; hi < n; hi++) {
            sum += a[hi];
            // all a[i] >= 1, so this always terminates
            while (sum > x) sum -= a[lo++];
            if (sum == x) count++;
        }

        io.println(count);
        io.flush();
    }

    // ---------- reusable harness (00-Java-Toolkit.md §3) ----------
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

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            long x = 0;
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

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Restart sum per start | `O(n²)` | `O(1)` | TLE (~200 s) |
| Prefix + binary search | `O(n log n)` | `O(n)` | Passes, more code |
| Prefix + hash map | `O(n)` avg | `O(n)` | Passes, boxes keys |
| **Two-pointer window** | `O(n)` | `O(1)` extra | **Accepted**, best |

---

## 7. Gotchas

- **`sum` must be `long`.** `2·10⁵` values of `10⁹` each reach
  `2·10¹⁴`, about `10⁵` times past `Integer.MAX_VALUE`. Toolkit trap
  3, and the single most common wrong answer here.
- **Compare `sum > x`, not `sum >= x`.** Shrinking on `>=` would
  destroy the window in the very iteration where it equals `x`, and
  you would count zero.
- **The window may go empty and that is fine.** If one element alone
  exceeds `x`, `lo` passes `hi` and `sum` becomes `0`; since `x ≥ 1`,
  `0 == x` is never true, so nothing is miscounted.
- **This pointer is only legal because values are positive.** Copying
  it to Subarray Sums II (problem 30, where `aᵢ` may be negative) is a
  wrong answer, not a slow one — the sum is no longer monotone in the
  window width.
- **`Scanner` will TLE.** `2·10⁵` tokens through its regex path is
  toolkit trap 1. `count` itself is safe as an `int`: at most one
  window per right endpoint, so at most `n` of them.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you *notice* the
  positivity constraint and say out loud why it licenses a window.
  Candidates who jump straight to a hash map get a correct answer and
  a follow-up they did not expect: "can you do it in `O(1)` space?"
- **The proof they want.** Not the code — the monotonicity argument:
  "prefix sums are strictly increasing, so for each right end there is
  at most one valid left end, and it never moves backwards." Two
  sentences, and it justifies the whole loop.
- **The follow-up they ask next.** "Now allow negative numbers." That
  is LC 560 / CSES 1661, and the honest answer is that the window dies
  and you switch to prefix sums in a hash map. Being able to say
  *which* property broke is the signal.
- **Where the pattern transfers.** Every monotone-window problem: LC
  209 (shortest window ≥ target), LC 713 (product below `k`, monotone
  because factors are `≥ 1`), LC 1004, and the whole
  longest-substring-with-a-constraint family.
