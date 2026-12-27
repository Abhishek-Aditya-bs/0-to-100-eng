# 07. Bubble Sort Rounds I

> **CSES 3151** · [Task page](https://cses.fi/problemset/task/3151)
> **Difficulty** ★★★☆☆ · **Pattern** Max left-inversions, Fenwick tree
> **LeetCode cousin** Count of Smaller Numbers After Self (315)
> **Harness** FastIO required

---

## 1. The problem

You are given an array of `n` integers. One **round** of bubble sort is
one left-to-right scan: for `i = 0 … n-2`, swap `a[i]` and `a[i+1]` if
`a[i] > a[i+1]`. Print how many rounds it takes to sort the array. A
round that changes nothing is not counted, so a sorted input gives `0`.

**Input** — line 1: `n`. Line 2: `n` integers `x₁ … xₙ`.

**Output** — one integer, the number of rounds.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input          Output
5              3
3 2 4 1 4
```

`3 2 4 1 4` → `2 3 1 4 4` → `2 1 3 4 4` → `1 2 3 4 4`. Three rounds,
and the third was needed — the array was not sorted before it.

---

## 2. What is really being asked

**Classification first.** Nothing in Additional Problems shares a
technique, so name the real one before you start. This is an
**inversion-counting** problem in a simulation costume — it belongs
next to the counting-inversions material in
[02 — Sorting and Searching](../02-Sorting-and-Searching/), and the
data structure it needs is the Fenwick tree from
[05 — Range Queries](../05-Range-Queries/). The word "bubble sort" is
scenery; you will never run a bubble sort.

**The quantity to find.** For each element define

```
c(j) = how many elements strictly greater than a[j]
       sit to the LEFT of index j
```

**Read it as:** `c(j)` counts the elements that must still get out of
`a[j]`'s way before `a[j]` is home.

**The claim that solves it.** One round decreases every positive `c(j)`
by exactly one, and never touches a zero. So the process ends after
`max c(j)` rounds — and that maximum is the answer. Section 4 shows the
small cases that make this feel forced rather than lucky.

**So the work is:** stream left to right asking "how many seen values
are greater than this one?" — a prefix-count query over values, i.e. a
Fenwick tree on compressed coordinates.

---

## 3. Brute force

**The honest first idea.** Do what the statement says. Run a pass,
check whether any swap happened, repeat, count the passes.

**Cost.** Time `O(n²)`, space `O(n)`. A reversed array needs `n-1`
rounds and each round is `n-1` comparisons:

```
n = 2·10⁵  ⇒  rounds × comparisons = 2·10⁵ × 2·10⁵ = 4·10¹⁰
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the simulation is quadratic in the worst case and the
worst case is the easiest input to write down (`n, n-1, …, 2, 1`), so
it is certainly in the test set.

**The tempting half-fixes** — stop when a pass makes no swap, shrink
the scanned range each round — save a pass and a factor of two. Neither
changes `O(n²)`. Keep the simulation anyway as your oracle: diff it
against the real solution on random arrays of length `≤ 9` with values
in `1…5`, where ties are constant and the strict-versus-non-strict
comparison bug shows up immediately.

---

## 4. Optimal approach

Track `c` alongside the array and watch what one round does to it.

```
          a :  3   2   4   1   4
          c :  0   1   0   3   0      c = #bigger to the left

round 1   a :  2   3   1   4   4
          c :  0   0   2   0   0      every positive c fell by 1

round 2   a :  2   1   3   4   4
          c :  0   1   0   0   0

round 3   a :  1   2   3   4   4
          c :  0   0   0   0   0      all zero ⇒ sorted
```

**Why one round costs each element exactly one unit.** A pass carries a
running maximum `M` rightward. When the scan reaches element `x`:

1. `M ≤ x` — nothing bigger is left of `x`, so `c(x) = 0`. No swap at
   `x`; `x` becomes the new carry and its `c` stays `0`.
2. `M > x` — the carry *is* the nearest bigger element on `x`'s left
   and is sitting immediately left of `x` right now. They swap, `x`
   crosses exactly one bigger element, so `c(x)` drops by `1`.
3. `x` never gains a bigger element on its left — a swap always puts
   the smaller value first, so inversions are only destroyed.

**Invariant.** After `k` rounds every element has
`c(x) = max(0, c₀(x) − k)`, with `c₀` the count in the original array.
Sorted means every `c` is `0`, so the answer is `max c₀(x)`.

**Sanity on three-element cases**, where a wrong rule dies:

```
[3, 1, 2]  c = 0,1,1  ⇒  1 round     [1,2,3] after one pass ✓
[2, 3, 1]  c = 0,0,2  ⇒  2 rounds    [2,1,3] then [1,2,3]   ✓
[1, 2, 3]  c = 0,0,0  ⇒  0 rounds                           ✓
```

`[3,1,2]` has **two** inversions but needs one round: the answer is a
maximum, not a sum. That example kills the natural wrong guess.

**Computing `max c₀` in `O(n log n)`.** Sweep left to right with a
Fenwick tree indexed by compressed value. At index `i` you have
inserted `i` elements, so

```
greater = i − (how many inserted values are ≤ a[i])
```

**Read it as:** everything seen so far is either `≤ a[i]` or strictly
greater, so one prefix-sum query gives the count you want by
subtraction.

- `i` — 0-based index, hence also the count of elements already seen
- the prefix sum is over **ranks**, not values: `xᵢ` reaches `10⁹`, so
  a Fenwick array indexed by raw value is 4 GB

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int[] bit;
    static int m;

    static void add(int i) {
        for (; i <= m; i += i & -i) bit[i]++;
    }

    static int sum(int i) {
        int s = 0;
        for (; i > 0; i -= i & -i) s += bit[i];
        return s;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] a = new int[n];
        for (int i = 0; i < n; i++) a[i] = io.nextInt();

        int[] s = a.clone();            // coordinate compression
        Arrays.sort(s);
        m = 1;
        for (int i = 1; i < n; i++)
            if (s[i] != s[m - 1]) s[m++] = s[i];

        bit = new int[m + 1];
        int best = 0;
        for (int i = 0; i < n; i++) {
            int r = rank(s, a[i]);      // 1-based rank of a[i]
            int greater = i - sum(r);   // seen minus seen-not-greater
            if (greater > best) best = greater;
            add(r);
        }
        System.out.println(best);   // one line out: no buffer needed
    }

    static int rank(int[] s, int key) {
        int lo = 0, hi = m - 1;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (s[mid] < key) lo = mid + 1; else hi = mid;
        }
        return lo + 1;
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
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Simulate rounds | `O(n²)` | `O(n)` | ~400 s, TLE |
| Fenwick sweep | `O(n log n)` | `O(n)` | ~10 ms, AC |

`n log n` at `n = 2·10⁵` is ~`3.5·10⁶` Fenwick steps, three orders of
magnitude under budget. The Fenwick tree is not the bottleneck here —
`Scanner` would be.

---

## 7. Gotchas

- **Strict comparison.** Bubble sort swaps only when `a[i] > a[i+1]`,
  so `c` counts **strictly** greater elements. Counting `≥` breaks on
  `[4, 4]`, which needs `0` rounds but would report `1`.
- **The answer is a max, not a sum.** Total inversions for `[3,1,2]` is
  `2`; the answer is `1`. Counting inversions is the classic drill and
  the reflex is strong — resist it.
- **Already sorted prints `0`,** not `1`. There is no counted
  verification pass.
- **`n = 1`** must survive the compression loop: `m` starts at `1`, the
  dedupe loop never runs, answer `0`.
- **`Arrays.sort(int[])`** is dual-pivot quicksort with an adversarial
  worst case (trap 4, 00-Java-Toolkit.md). Safe on CSES, which has no
  hacking; shuffle first on Codeforces.

---

## 8. Interview angle

- The interviewer is checking whether you simulate or model. Saying
  "bubble sort's round count is `max_j` (number of larger elements
  left of `j`)" in the first thirty seconds is the whole signal.
- **Expected follow-up:** "now print the array after exactly `k`
  rounds." That is Bubble Sort Rounds II — and it is not the same
  technique, because the `c` values alone do not reconstruct an
  ordering. See file 08.
- **Second follow-up:** "prove the `c` decrement." Give the carry
  argument from §4 — a pass carries a running maximum rightward, and
  each element crosses at most one bigger element per pass.
- **Transfers to:** LeetCode 315 (Count of Smaller Numbers After Self)
  and 493 (Reverse Pairs) — same Fenwick-over-compressed-values sweep,
  different aggregation at the end.
