# 04. K Subset Sums I

> **CSES 3108** · [Task page](https://cses.fi/problemset/task/3108)
> **Difficulty** ★★★★☆ · **Pattern** Best-first search over subsets with a heap
> **LeetCode cousin** Find the K-Sum of an Array (2386)
> **Harness** FastIO required

## 1. The problem

Given `n` integers, consider all `2ⁿ` subsets, including the empty one
whose sum is `0`. Print the `k` smallest subset sums, in
non-decreasing order. Values may be negative.

**Input.** Line 1: `n` and `k`. Line 2: `n` integers `x₁ … xₙ`.

**Output.** `k` integers: the `k` smallest subset sums, ascending.

| Quantity | Range |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `k` | `1 ≤ k ≤ min(2ⁿ, 2·10⁵)` |
| `xᵢ` | `−10⁹ ≤ xᵢ ≤ 10⁹` |
| Time limit | 1.00 s |

**Example.**

```
Input          Output
4 9            -3 -2 0 0 1 1 3 3 4
1 6 3 -3
```

The smallest sum is `{-3}`. Next is `{1,-3} = -2`. Two subsets tie at
`0` — the empty set and `{3,-3}` — so `0` is printed twice.

## 2. What is really being asked

**`2ⁿ` is a bluff.** With `n = 2·10⁵` there are more subsets than
atoms, but you only need the `k ≤ 2·10⁵` cheapest. That is a **k-best
enumeration** problem: build a search tree over subsets where every
child costs at least as much as its parent, then pop `k` times from a
min-heap. The tree is never materialised.

**Negatives are a change of variable, not a new problem.** Let
`base = Σ xᵢ over the negative xᵢ` — the sum of the "always on"
discounts. Replace every `xᵢ` by `|xᵢ|`. Then

```
sum(T) = base + Σ_{i ∈ T'} |xᵢ|
T' = { i : xᵢ ≥ 0 and i ∈ T }  ∪  { i : xᵢ < 0 and i ∉ T }
```

**Read it as:** flipping a negative element's membership flips the sign
of its contribution, so "include a negative" and "exclude its
absolute value" are the same decision wearing different clothes.

- `T`, `T'` — a subset of the original array and its counterpart in
  the absolute-value array; `base` is a constant offset

`T ↦ T'` is a bijection (complementing the negative positions is its
own inverse), so the multiset of sums is exactly
`base + {subset sums of |x|}`. **Now every value is `≥ 0` and the
empty subset really is the smallest.**

## 3. Brute force

Enumerate all `2ⁿ` subset sums, sort, print the first `k`.

**Cost.** Time `O(2ⁿ · n)`, space `O(2ⁿ)`.

```
n = 2·10⁵  ⇒  2ⁿ ≈ 10⁶⁰²⁰⁰ sums
Java does ~10⁸ simple ops/s  ⇒  heat death first  ⇒  TLE
```

Even `n = 40` is `10¹²` subsets. The constraint `k ≤ 2ⁿ` only makes
the answer well defined for tiny `n`; it is not a hint that `2ⁿ` is.

**The tempting DP is dead too.** Subset-sum DP indexed by value needs
`4·10¹⁴` cells — the sums span `[−2·10¹⁴, 2·10¹⁴]`.

## 4. Optimal approach

Sort the absolute values ascending: `a[0] ≤ a[1] ≤ … ≤ a[n-1]`, all
`≥ 0`. Represent a non-empty subset by the pair `(s, i)` where `i` is
its **largest index** and `s` its sum. Give `(s,i)` two children:

```
 add      →  (s + a[i+1],          i+1)   keep a[i], take a[i+1] too
 replace  →  (s − a[i] + a[i+1],   i+1)   swap a[i] out for a[i+1]
```

Both children have sum `≥ s`, because `a[i+1] ≥ 0` for the first and
`a[i+1] ≥ a[i]` for the second. So the tree rooted at `(a[0], 0)` is
**monotone**, and a min-heap pops its nodes in sorted order.

Every non-empty subset appears exactly once. Given
`S = {i₁ < … < i_t}`, its unique parent is: drop `i_t` if
`i_t = i_{t-1} + 1`, otherwise lower `i_t` to `i_t − 1`. Those are
precisely the inverses of *add* and *replace*.

The sample, `|x|` sorted to `[1, 3, 3, 6]` with `base = −3`:

```
              (1,0)            pop 2  → -3 + 1 = -2
             ╱     ╲
        (4,1)       (3,1)      pop 3  → -3 + 3 =  0
        ╱   ╲       ╱   ╲
   (7,2)  (4,2) (6,2)  (3,2)

 printed:  -3  -2  0  0  1  1  3  3  4
            ▲   ▲  ▲
            │   │  └ (3,1)
            │   └── (1,0)
            └────── empty subset, base itself
```

**The steps.**

1. Read the array. Accumulate `base += xᵢ` for every negative `xᵢ`,
   then store `a[i] = |xᵢ|`.
2. Shuffle and sort `a` ascending (toolkit trap 4).
3. Print `base` — the empty subset, always the smallest.
4. Push `(a[0], 0)` into a min-heap keyed on `s`.
5. Repeat `k − 1` times: pop `(s, i)`, print `base + s`, and if
   `i + 1 < n` push both children.

**Invariant.** After `c` pops the heap holds exactly the subsets whose
parent has been popped but which have not; the smallest of those is the
`(c+1)`-th smallest sum overall. The heap never exceeds
`1 + 2(k−1) < 2k` entries, which is why `n` can be `2·10⁵` while the
search only ever touches a short prefix of the sorted `a`.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    static long[] hs;   // heap keys: subset sums
    static int[] hi;    // heap payload: largest index used
    static int sz;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = (int) io.nextLong();
        int k = (int) io.nextLong();
        int[] a = new int[n];
        long base = 0;
        for (int i = 0; i < n; i++) {
            int v = (int) io.nextLong();
            if (v < 0) { base += v; v = -v; }   // fold negatives
            a[i] = v;
        }
        shuffleSort(a);

        hs = new long[2 * k + 4];
        hi = new int[2 * k + 4];
        sz = 0;

        io.print(base);                 // the empty subset
        if (k > 1) push(a[0], 0);
        for (int c = 1; c < k; c++) {
            long s = hs[0];
            int i = hi[0];
            io.print(' ');
            io.print(base + s);
            pop();
            if (i + 1 < n) {
                push(s + a[i + 1], i + 1);          // add
                push(s - a[i] + a[i + 1], i + 1);   // replace
            }
        }
        io.println();
        io.flush();
    }

    static void push(long s, int i) {
        int c = sz++;
        hs[c] = s; hi[c] = i;
        while (c > 0) {
            int p = (c - 1) >> 1;
            if (hs[p] <= hs[c]) break;
            swap(p, c);
            c = p;
        }
    }

    static void pop() {
        sz--;
        hs[0] = hs[sz]; hi[0] = hi[sz];
        int c = 0;
        while (true) {
            int l = 2 * c + 1, r = l + 1, m = c;
            if (l < sz && hs[l] < hs[m]) m = l;
            if (r < sz && hs[r] < hs[m]) m = r;
            if (m == c) break;
            swap(m, c);
            c = m;
        }
    }

    static void swap(int i, int j) {
        long t = hs[i]; hs[i] = hs[j]; hs[j] = t;
        int u = hi[i]; hi[i] = hi[j]; hi[j] = u;
    }

    // shuffle kills the quicksort adversarial case
    static void shuffleSort(int[] a) {
        Random rnd = new Random();
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = a[i]; a[i] = a[j]; a[j] = t;
        }
        Arrays.sort(a);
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

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            long x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        void print(Object o) { sb.append(o); }
        void println()       { sb.append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Enumerate `2ⁿ` sums | `O(2ⁿ·n)` | `O(2ⁿ)` | impossible |
| Subset-sum DP on values | `O(n·range)` | `O(range)` | `4·10¹⁴` — MLE |
| Sort + best-first heap | `O(n log n + k log k)` | `O(n + k)` | `~6·10⁶` — AC |

## 7. Gotchas

- **The empty subset counts.** Its sum is `0` before the transform and
  `base` after it, and it is always the first line of output. Forget
  it and every answer is shifted by one.
- **`base` and every sum need `long`.** `2·10⁵ × 10⁹ = 2·10¹⁴`,
  a thousand times past `int`. The heap key array must be `long[]`.
- **Duplicates are real.** Two different subsets tying at `0` both get
  printed in the sample. Never de-duplicate the heap.
- **Do not `PriorityQueue<long[]>`.** `2k` boxed pops with an array
  allocation each is the difference between `0.2 s` and `TLE` — see
  toolkit trap 7. The hand-rolled parallel-array heap above is the
  point of the exercise.
- **Guard `k == 1`:** the loop body never runs, so `hs[0]` is never
  read. Zeros in the input are fine — they join the non-negative
  bucket and correctly double each reachable sum's multiplicity.

## 8. Interview angle

- The phrase to say first is **"k-best enumeration"**. Any problem of
  the form "the `k` smallest/largest things over an exponential set"
  is a monotone search tree plus a heap; the only real work is
  designing children that are (a) never cheaper than the parent and
  (b) reach every element exactly once.
- The interviewer will push on **exactly once**. Have the parent rule
  ready: drop the largest index if it is adjacent to the previous one,
  otherwise decrement it. That is the proof, in one sentence.
- Follow-up: "now the `k` *largest*" — negate every element, rerun,
  negate the output. "Now exactly `m` elements" is the sequel,
  [05](05-3109-k-subset-sums-ii.md).
- Transfers to LeetCode 2386 *Find the K-Sum of an Array* (identical,
  negative fold included) and LeetCode 373 *K Pairs with Smallest
  Sums*, the same heap over a two-dimensional state.
