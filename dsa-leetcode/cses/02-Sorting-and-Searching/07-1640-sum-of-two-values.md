# 07. Sum of Two Values

> **CSES 1640** · [Task page](https://cses.fi/problemset/task/1640)
> **Difficulty** ★★☆☆☆ · **Pattern** Sorted two pointers / complement
> **LeetCode cousin** Two Sum (LC 1) — identical, except CSES wants
> 1-based positions and the literal word `IMPOSSIBLE`
> **Harness** FastIO required

---

## 1. The problem

Given an array of `n` integers and a target `x`, find **two distinct
positions** whose values sum to `x`.

**Input.** Line 1: `n` and `x`. Line 2: the `n` values `a₁ … aₙ`.

**Output.** The two positions, `1`-based, separated by a space. Any
valid pair is accepted. If none exists, print `IMPOSSIBLE`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `x`, `aᵢ` | `1 ≤ x, aᵢ ≤ 10⁹` |
| Time / memory | 1.00 s · 512 MB |

**Example.**

```
Input
4 8
2 7 5 1

Output
2 4
```

Position `2` holds `7`, position `4` holds `1`, and `7 + 1 = 8`. No
other pair works here, but if one did, printing it would be equally
correct.

---

## 2. What is really being asked

**This is Two Sum, and the only new thing is the bookkeeping.** CSES
asks for *positions*, not values — so whatever you do to the array,
each element has to carry its original index along with it. That one
requirement is what makes this problem worth a file: the algorithm is
five lines, and the bug is always in the indices.

**Two honest solutions exist and they are genuinely different.** The
complement hash map is `O(n)` and never reorders anything. The sorted
two-pointer scan is `O(n log n)`, stays entirely in primitives, and —
crucially — is the one that generalises to 3Sum and 4Sum. Learn both
and know why you would pick each.

**The two-pointer idea in one sentence.** On a sorted array, the sum
of the outermost pair tells you which end is at fault: too small means
the left element is too small for *every* partner that remains, too
large means the right element is too large for every partner that
remains. Each comparison eliminates an entire element, so one pass
suffices.

---

## 3. Brute force

**The honest first idea, said out loud.** "Two nested loops over all
pairs `i < j`; print the first pair that sums to `x`."

**Cost.** Time `O(n²)`, space `O(1)`.

```
n = 2·10⁵  ⇒  n²/2 = 2·10¹⁰ pairs
Java ≈ 10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

It is correct and it is the right first sentence in an interview —
just never the last one. Note that it also has the one virtue the
optimal solutions lack: it needs no extra memory at all, which
matters if the follow-up ever pins memory rather than time.

---

## 4. Optimal approach

Pack each value with its original 1-based position into a single
`long`, sort, then walk two pointers inward.

```
 a = [2, 7, 5, 1]                         x = 8

 pack as value<<32 | position
   (2,1)  (7,2)  (5,3)  (1,4)
 sort by the high 32 bits (the value)
   (1,4)  (2,1)  (5,3)  (7,2)
     ↑                    ↑
     lo                   hi

 1 + 7 = 8 = x   → positions 4 and 2   → print "2 4"

 sum < x → lo++   a[lo] is too small for EVERY partner left
 sum > x → hi--   a[hi] is too big   for EVERY partner left
```

**Why each move is safe.** Suppose `a[lo] + a[hi] < x`. Every element
still in play sits at index `≤ hi`, so its value is `≤ a[hi]`, so its
sum with `a[lo]` is also `< x`. Therefore `a[lo]` cannot be half of
any remaining solution and discarding it loses nothing. The `sum > x`
case is the mirror image.

**Read it as:** each comparison removes one element that is provably
in no surviving solution, so `n` comparisons settle the whole array.

- This monotonicity is the entire licence for two pointers. It exists
  only because the array is sorted — which is why the packing step
  comes first.

**The steps.** Read the values, packing each as
`(long) value << 32 | position`; shuffle and sort; run `lo = 0`,
`hi = n − 1` inward; on a hit print the two decoded positions,
smaller first; if the pointers meet, print `IMPOSSIBLE`.

**Invariant.** At all times, if a solution exists anywhere in the
array then one exists with both elements inside `[lo, hi]`.

**The `O(n)` alternative.** Walk the array once with a
`HashMap<Integer,Integer>` from value to position. For each `aᵢ`, look
up `x − aᵢ` *before* inserting `aᵢ` — that ordering is what stops the
map from matching an element with itself. Asymptotically better, and
on this judge it is a wash: `2·10⁵` boxed map operations cost about
what the sort costs, and the packed sort has no boxing at all.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        long x = io.nextLong();

        // value<<32 | 1-based position: sort orders by value
        long[] v = new long[n];
        for (int i = 0; i < n; i++) {
            v[i] = (long) io.nextInt() << 32 | (i + 1);
        }
        shuffleSort(v);

        int lo = 0, hi = n - 1;
        while (lo < hi) {
            long sum = (v[lo] >> 32) + (v[hi] >> 32);
            if (sum == x) {
                int p = (int) v[lo], q = (int) v[hi];
                io.println(Math.min(p, q) + " " + Math.max(p, q));
                io.flush();
                return;
            }
            if (sum < x) lo++;     // left value too small
            else hi--;             // right value too big
        }

        io.println("IMPOSSIBLE");
        io.flush();
    }

    // shuffle first: kills quicksort's adversarial worst case
    static void shuffleSort(long[] a) {
        Random rnd = new Random();
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            long t = a[i]; a[i] = a[j]; a[j] = t;
        }
        Arrays.sort(a);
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
            int r = 0;
            while (c >= '0') { r = r * 10 + c - '0'; c = read(); }
            return neg ? -r : r;
        }

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            long r = 0;
            while (c >= '0') { r = r * 10 + c - '0'; c = read(); }
            return neg ? -r : r;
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
| All pairs | `O(n²)` | `O(1)` | TLE (~200 s) |
| Sort + binary search | `O(n log n)` | `O(n)` | Accepted |
| `HashMap` complement | `O(n)` | `O(n)` boxed | Accepted |
| Pack + sort + 2 ptrs | `O(n log n)` | `O(n)` | **Accepted**, best |

---

## 7. Gotchas

- **Sorting destroys the positions — pack them in first.** Sorting a
  bare `int[]` and then printing `lo + 1` and `hi + 1` prints indices
  into the *sorted* array, which is the single most common wrong
  answer here.
- **Positions are 1-based.** Pack `i + 1`, not `i`.
- **Print `IMPOSSIBLE` exactly.** Uppercase, one word, no quotes, no
  trailing text. `-1` or `Impossible` is a wrong answer.
- **`aᵢ + aⱼ` reaches `2·10⁹`.** That is inside `int` by 7%, which is
  no margin at all — keep `sum` and `x` as `long` and stop thinking
  about it (toolkit trap 3).
- **Duplicate values are fine, the same position is not.** With
  `x = 4, a = [2, 2]` the answer is `1 2`. In the hash-map version you
  must look up the complement *before* inserting the current element,
  or you will report position `i` twice.
- **`n = 1` must print `IMPOSSIBLE`.** The `while (lo < hi)` guard
  handles it — a `do/while` would not.

---

## 8. Interview angle

- **What the interviewer probes.** Not Two Sum itself — everyone has
  it memorised — but whether you reach for the hash map or the two
  pointers, and whether you can say what each one buys. Hash map:
  `O(n)`, preserves order, needs `O(n)` memory. Two pointers: needs a
  sort, but is in-place, allocation-free, and extends upward.
- **The follow-up they ask next.** "Three values summing to `x`."
  This is where the choice pays off: fix one element, run the same
  two-pointer scan on the rest, `O(n²)` overall — LC 15 (3Sum), and
  CSES 1641 immediately after this one. The hash map does not
  generalise nearly as cleanly.
- **The harder follow-up.** "The array is sorted already and memory is
  `O(1)`." Then two pointers is the only answer, and the hash map is
  disqualified — a good reminder that "asymptotically faster" and
  "better here" are different claims.
- **Where the pattern transfers.** LC 1 (Two Sum), LC 167 (Two Sum
  II), LC 15 (3Sum), LC 16 (3Sum Closest), LC 18 (4Sum), LC 11
  (Container With Most Water) — the entire converging-pointer family
  descends from this five-line loop.
