# 16. Distinct Values Subarrays

> **CSES 3420** · [Task page](https://cses.fi/problemset/task/3420)
> **Difficulty** ★★☆☆☆ · **Pattern** Two pointers, count per right end
> **LeetCode cousin** Longest Substring Without Repeating Characters — LC 3
> **Harness** FastIO required

## 1. The problem

Given an array of `n` integers, count the contiguous subarrays in
which every element is distinct. A subarray is a slice `a[l…r]`; it
qualifies when no value repeats inside it.

**Input.** First line: `n`. Second line: `x₁ … xₙ`.

**Output.** One integer: the number of subarrays with distinct values.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| Answer | up to `n(n+1)/2 ≈ 2·10¹⁰` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
4
1 2 1 3

Output:
8
```

The four singletons, then `[1,2]`, `[2,1]`, `[1,3]`, `[2,1,3]`.
`[1,2,1]` and the whole array are out — both contain `1` twice.

## 2. What is really being asked

**This is LC 3 with a counter bolted on.** The classic problem asks
for the *longest* window with no repeat; this one asks *how many*
windows have no repeat. Same window, different accumulator.

**Count by right endpoint, never by pair.** Fix `r`. Let `l(r)` be the
smallest start such that `a[l(r)…r]` is duplicate-free. Then every
start in `l(r), l(r)+1, …, r` works and every start below `l(r)` does
not — so `r` contributes exactly `r - l(r) + 1` subarrays. Sum over
`r` and you have the answer, with no subarray ever enumerated.

**The load-bearing fact is that `l(r)` is non-decreasing.** If a
window starting at `l` is dirty, every window starting further left
and ending at the same place contains it and is dirty too. So the left
pointer never needs to walk backwards, which is exactly what makes
*two pointers* legal rather than two nested loops in disguise.

## 3. Brute force

**The honest first idea.** Two nested loops over `l` and `r`, and a
`HashSet` that you clear each time `l` advances; break out as soon as
an element repeats.

**Cost.** Time `O(n²)` in the worst case, space `O(n)`.

```
all values distinct  ⇒  no loop ever breaks early
pairs = n(n+1)/2 = 2·10⁵ · 2·10⁵ / 2 = 2·10¹⁰ set operations
Java with HashSet ~10⁷ ops/s  ⇒  ~2000 s  ⇒  TLE (limit 1.00 s)
```

The early break feels like it should save you, but it is precisely the
all-distinct input — the one CSES will include — where it never fires.
Even with a plain `boolean[]` instead of the set, `2·10¹⁰` steps is
~200 s.

**The tell.** The inner loop restarts from scratch for every `l` and
rediscovers the same duplicates. Whenever an inner loop recomputes
something the previous outer step already knew, a pointer that only
moves forward is waiting to be found.

## 4. Optimal approach

Walk `r` left to right. Keep `last[v]`, the most recent index where
value `v` appeared, and a left bound `l`. When `a[r]` was last seen at
an index `≥ l`, that occurrence is inside the window, so jump `l` to
one past it.

```
a = 1 2 1 3        index: 0 1 2 3
                                       add     total
r=0  [1]           l=0   1-0+1 = 1      +1       1
r=1  [1 2]         l=0   1-0+1 = 2      +2       3
r=2   1[2 1]       l=1   2-1+1 = 2      +2       5
      └ last[1]=0 ≥ l ⇒ l = 0+1 = 1
r=3   1[2 1 3]     l=1   3-1+1 = 3      +3       8
                                        answer = 8
```

**Read it as:** the bracket is the largest duplicate-free window
ending at `r`; its width is exactly how many new subarrays that `r`
creates.

- `l` — smallest legal start for the current `r`
- `last[v]` — index of the previous occurrence of `v`, or `-1`

**The steps.**

1. Compress the values to `0…n-1` so `last` can be an `int[]` rather
   than a `HashMap` (toolkit trap 6). Sort `(value << 32 | index)`
   pairs and hand out ranks in sorted order.
2. Set `l = 0`, `ans = 0`, `last[*] = -1`.
3. For `r = 0 … n-1`: let `c = comp[r]`. If `last[c] ≥ l`, set
   `l = last[c] + 1`. Then set `last[c] = r` and add `r - l + 1` to
   `ans`.
4. Print `ans` as a `long`.

**Invariant.** At the top of each iteration, `a[l…r-1]` is
duplicate-free and `l` is the smallest index for which that holds.

**Why the jump is safe, not greedy guesswork.** Suppose `a[r]` last
occurred at `j ≥ l`. Any window `[i, r]` with `i ≤ j` contains both
occurrences, so it is dirty — none of those starts is ever valid again
for any later `r` either, since the window only grows to the right.
Setting `l = j + 1` therefore discards exactly the impossible starts
and nothing else. `l` moves at most `n` times in total, so the whole
scan is `O(n)`.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();

        long[] pk = new long[n];
        for (int i = 0; i < n; i++) {
            long v = io.nextInt();
            pk[i] = v << 32 | i;   // key = value, payload = index
        }
        Arrays.sort(pk);

        int[] comp = new int[n];   // value ranks, 0..n-1
        int rank = -1;
        long prev = -1;
        for (int s = 0; s < n; s++) {
            long v = pk[s] >>> 32;
            if (v != prev) { rank++; prev = v; }
            comp[(int) pk[s]] = rank;
        }

        int[] last = new int[rank + 1];
        Arrays.fill(last, -1);

        long ans = 0;              // up to 2·10^10: must be long
        int l = 0;
        for (int r = 0; r < n; r++) {
            int c = comp[r];
            if (last[c] >= l) l = last[c] + 1;
            last[c] = r;
            ans += r - l + 1;      // starts l..r all work
        }

        io.println(ans);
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
            int v = 0;
            while (c >= '0') { v = v * 10 + c - '0'; c = read(); }
            return neg ? -v : v;
        }

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| Nested loops + HashSet | `O(n²)` | `O(n)` | ~2000 s, TLE |
| Nested loops + boolean[] | `O(n²)` | `O(n)` | ~200 s, TLE |
| Two pointers + compression | `O(n log n)` | `O(n)` | ~30 ms |

The `log n` is the one compression sort. The scan itself is `O(n)`:
`r` advances `n` times and `l` advances at most `n` times, total.

## 7. Gotchas

- **`ans` must be `long`.** With all values distinct the answer is
  `n(n+1)/2 ≈ 2·10¹⁰`, ten times over `Integer.MAX_VALUE`. An `int`
  accumulator silently wraps negative — toolkit trap 3.
- **`last[c] >= l`, not `last[c] != -1`.** A value may have occurred
  earlier in the array but *before* the current window. That is not a
  conflict, and treating it as one shrinks the window wrongly. The
  `-1` initialiser exists only so the comparison is false at `l = 0`.
- **Never move `l` backwards.** Writing `l = last[c] + 1`
  unconditionally, without the `>= l` guard, can rewind `l` and
  double-count. Assign only when the old occurrence is inside.
- **`xᵢ` reaches `10⁹`, so an `int[]` indexed by value is 4 GB.**
  Compress, or use a `HashMap` and accept the constant. Packing the
  index into the low 32 bits makes every sort key unique, which is
  also a cheap hedge against quicksort's worst case (trap 4).
- **Add before or after updating `last`?** Either, as long as `l` is
  already corrected. Update `last[c] = r` after the jump test, never
  before — otherwise the test compares `r` against itself.

## 8. Interview angle

- **What is probed:** can you count without enumerating? The phrase
  "`r` contributes `r - l + 1` subarrays" is the one sentence the
  interviewer is waiting to hear. It is the same move as LC 713
  (Subarray Product Less Than K) and LC 2461.
- **The proof they want:** why the left pointer never retreats. State
  it as monotonicity — a dirty window stays dirty when you extend it
  leftwards — and the `O(n)` bound follows immediately from "each
  pointer advances at most `n` times".
- **The follow-up:** "count subarrays with **at most k** distinct
  values." Same window, but now you carry a frequency array and a
  distinct counter. Then "**exactly k**" — answer it as
  `atMost(k) - atMost(k-1)`, which is the trick that unlocks a whole
  family (LC 992, LC 1248).
- **Transfers to:** LC 3, LC 713, LC 992, LC 1358 (Number of
  Substrings Containing All Three Characters) — all "slide a window,
  add the window width at each right endpoint".
