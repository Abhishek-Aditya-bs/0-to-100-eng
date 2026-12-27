# 30. List of Sums

> **CSES 2414** · [Task page](https://cses.fi/problemset/task/2414)
> **Difficulty** ★★★★☆ · **Pattern** Peel the multiset, guess one value
> **LeetCode cousin** Find Original Array From Doubled Array (2007)
> **Harness** BufferedReader is fine

---

## 1. The problem

List `A` holds `n` positive integers. List `B` holds the sum of **every
unordered pair** of elements of `A`, so `|B| = n(n−1)/2`. Given `B`,
reconstruct **some** valid `A`. A valid `A` is guaranteed to exist.

**Input** — line 1: `n`. Line 2: the `n(n−1)/2` values of `B`.

**Output** — the `n` values of `A`, in any order. Any valid answer is
accepted.

| Quantity | Bound |
|---|---|
| `n` | `3 ≤ n ≤ 100` |
| `\|B\|` | up to `4950` |
| Values of `A` | `1 … k`, with `k ≤ 10⁹` |
| Time limit | 1.00 s |

**Example**

```
Input                    Output
4                        1 3 3 3
4 4 4 6 6 6
```

The statement says both `[1,3,3,3]` and `[2,2,2,4]` are accepted — the
program below prints `2 2 2 4`. Check it: `2+2` three times gives
`4 4 4`, and `2+4` three times gives `6 6 6`. Correct.

---

## 2. What is really being asked

**Classification first.** This is a **multiset-peeling reconstruction**
— the same shape as *Find Original Array From Doubled Array* and the
classic turnpike problem, and it sits closest to the constructive work
in [14 — Construction Problems](../14-Construction-Problems/) with a
counting-argument flavour from
[16 — Counting Problems](../16-Counting-Problems/). There is no DP, no
graph, no search tree — but it does need one small, *bounded* guess.

**The one fact that unlocks everything.** Sort `A` so that
`a₁ ≤ a₂ ≤ … ≤ aₙ`, and sort `B`. Then

```
b[0] = a₁ + a₂      (the two smallest values)
b[1] = a₁ + a₃      (the next smallest possible sum)
```

`b[0]` is forced: no pair can beat the two smallest. `b[1]` is forced
too — every other sum is at least `a₁ + a₃`, because `a₂ + a₃ ≥ a₁+a₃`
and `a₁ + a₄ ≥ a₁ + a₃`.

**Two equations, three unknowns.** You know `a₁+a₂` and `a₁+a₃` but
that pins down neither. One more equation does it: `a₂ + a₃`. It is
*somewhere* in `B` — you just do not know where. So **guess its
index**, and §4 shows the guess ranges over only `n − 2` positions.

**Once `a₁` is known the rest is mechanical.** Everything else falls
out by repeatedly taking the smallest surviving sum and subtracting
`a₁`. That is the peel.

---

## 3. Brute force

The honest first idea: `a₂ + a₃` is one of the `n(n−1)/2` entries of
`B`, so try them all. For each guess compute

```
a₁ = ( (a₁+a₂) + (a₁+a₃) − (a₂+a₃) ) / 2 = (b[0] + b[1] − b[j]) / 2
```

and run a full peel to check. Each peel removes `n(n−1)/2` sums from a
multiset.

**Cost.** Time `O(|B|² log|B|)`, space `O(|B|)`.

```
|B|      = 4950 candidate guesses
each peel = 4950 multiset deletes
total    ≈ 2.45·10⁷ hash-map operations
Java ~10⁷ boxed-map ops/s  ⇒  ~2.5 s  ⇒  TLE (limit 1.00 s)
```

Notice how *close* it is — this is the rare CSES problem where the
brute force is only one small observation away from passing. That
observation (§4.1) cuts `4950` guesses down to `98`, a 50× saving, and
the same code then runs in milliseconds. **Do not** try to speed up the
peel instead; the peel is already optimal.

---

## 4. Optimal approach

### 4.1 Where `a₂ + a₃` can hide

Which sums can be **strictly smaller** than `a₂ + a₃`? Take any pair
`(a_p, a_q)` with `2 ≤ p < q`. Then `a_p ≥ a₂` and `a_q ≥ a₃`, so
`a_p + a_q ≥ a₂ + a₃`. So **every sum below `a₂+a₃` must involve `a₁`**
— and there are only `n − 1` of those.

```
sorted B:  b0   b1   b2   …            b[n−1]  …        (4950 wide)
           ─────────── at most n−1 sums that use a₁ ──┐
           a₁+a₂ a₁+a₃  …                             │
                                 a₂+a₃ sits here ─────┘ or earlier
```

**Read it as:** at most `n−1` entries can precede `a₂+a₃`, and two of
them are `b[0]` and `b[1]`, so some index `j ∈ [2, n−1]` carries the
value `a₂+a₃`. Ties do not matter — equal values are interchangeable,
so hitting *any* index with the right value is enough.

That is `n − 2 ≤ 98` guesses instead of `4950`.

### 4.2 The peel

Fix a candidate `a₁`. Keep `B` as a multiset. Then:

```
repeat for i = 2 … n:
    m  = smallest value still in the multiset
    aᵢ = m − a₁
    remove a₁+aᵢ, a₂+aᵢ, …, a_{i−1}+aᵢ  from the multiset
```

**Why the smallest survivor is always `a₁ + aᵢ`.** After step `i−1` you
have removed exactly the sums among `{a₁ … a_{i−1}}`. Every sum left
involves at least one index `≥ i`, so it is at least `a₁ + aᵢ` — and
`a₁ + aᵢ` is itself still present. So the minimum *is* `a₁ + aᵢ`.

Worked on the sample, with `a₁ = 2`:

```
multiset            take   deduce      remove
{4,4,4,6,6,6}        4     a₂ = 2      2+2=4
{4,4,6,6,6}          4     a₃ = 2      2+2, 2+2
{6,6,6}              6     a₄ = 4      2+4, 2+4, 2+4
{}                                     A = [2,2,2,4]  ✓
```

A candidate is rejected the moment a required sum is missing, `aᵢ`
would be non-positive, or the multiset does not empty exactly. Since a
valid `A` is guaranteed to exist, one candidate always survives.

**Invariant.** Before step `i`, the multiset holds exactly the sums of
pairs with at least one index `≥ i`, and `a₁ … a_{i−1}` are final.

**Cost.** `n − 2` candidates, each peeling `n(n−1)/2` sums with `O(1)`
hash operations: `98 · 4950 ≈ 4.9·10⁵` map operations. Instant.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;

public class Main {

    static int n, m;
    static long[] b;

    // given a candidate smallest element, peel the whole list or fail
    static long[] peel(long a1) {
        HashMap<Long, Integer> cnt = new HashMap<>();
        for (long v : b) cnt.merge(v, 1, Integer::sum);
        long[] a = new long[n];
        a[0] = a1;
        int ptr = 0;
        for (int i = 1; i < n; i++) {
            while (ptr < m && cnt.getOrDefault(b[ptr], 0) == 0) ptr++;
            if (ptr == m) return null;
            long ai = b[ptr] - a1;      // smallest left = a1 + a[i]
            if (ai < 1) return null;
            a[i] = ai;
            for (int t = 0; t < i; t++) {
                Integer c = cnt.get(a[t] + ai);
                if (c == null || c == 0) return null;
                cnt.put(a[t] + ai, c - 1);
            }
        }
        return a;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        m = n * (n - 1) / 2;
        b = new long[m];
        for (int i = 0; i < m; i++) b[i] = io.nextLong();
        Arrays.sort(b);

        for (int j = 2; j <= n - 1; j++) {
            long s = b[0] + b[1] - b[j];
            if (s < 2 || (s & 1L) != 0) continue;
            long[] a = peel(s / 2);
            if (a == null) continue;
            for (int i = 0; i < n; i++) {
                io.print(a[i]);
                io.print(i + 1 < n ? ' ' : '\n');
            }
            io.flush();
            return;
        }
    }

    // ---------- harness (00-Java-Toolkit.md §3) ----------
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

        int nextInt() throws IOException { return (int) nextLong(); }

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            long v = 0;
            while (c >= '0') { v = v * 10 + c - '0'; c = read(); }
            return neg ? -v : v;
        }

        void print(Object o) { sb.append(o); }
        void print(char c)   { sb.append(c); }

        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Guess every entry of `B` | `O(n⁴)` | `O(n²)` | ~2.5 s — TLE |
| Guess only `j ∈ [2, n−1]` | `O(n³)` | `O(n²)` | ~5·10⁵ ops — instant |

`O(n³)` is `n` candidates times `n²/2` deletions. The sort of `B` is
`O(n² log n)` and vanishes next to that.

---

## 7. Gotchas

- **Use `long`.** Two values up to `10⁹` sum to `2·10⁹`, which *just*
  fits an `int` — but `b[0] + b[1]` reaches `4·10⁹` and does not. The
  candidate formula is where the overflow bites (trap 3 in
  [00 — Java Toolkit](../00-Java-Toolkit.md)).
- **Reject odd candidates.** `b[0] + b[1] − b[j]` must be even *and* at
  least `2`, or `a₁` is not a positive integer. Skipping that check
  makes `peel` waste work and, worse, occasionally succeed with a
  fractional value silently truncated.
- **The `ptr` pointer must never rewind.** It only advances past values
  whose count has hit zero; because equal values are adjacent in the
  sorted array, the whole peel is `O(n²)` amortised rather than a fresh
  scan each step.
- **`aᵢ ≥ 1` is a real rejection, not decoration.** A wrong `a₁` often
  produces a negative `aᵢ` several steps in; without the check you
  finish the peel and print nonsense.
- **Any order is fine, but positivity is not optional.** The judge
  accepts a different `A` from the sample — do not chase the printed
  answer, check your own by re-deriving `B`.
- **Do not forget `j` ranges over `[2, n−1]`, not `[2, |B|)`.** The
  short range is the entire optimisation; the long one TLEs.

---

## 8. Interview angle

- **What is probed:** whether you can pin down the *extremes* of an
  unknown structure. "The smallest sum must be the two smallest
  elements" is the move; everything after it is bookkeeping. The same
  opening solves turnpike, *Find Original Array From Doubled Array*
  (2007) and *Find Array Given Subset Sums*.
- **The follow-up they ask next:** *"how many guesses do you need, and
  why?"* Answer with the counting argument — only sums containing `a₁`
  can precede `a₂+a₃`, and there are `n−1` of those. That single
  sentence is the difference between `O(n⁴)` and `O(n³)`.
- **Second follow-up:** *"what if `B` also contained `aᵢ + aᵢ`?"* Then
  `b[0] = 2a₁` and there is no guessing at all — `a₁` is handed to you.
  Recognising that the self-pairs are what make the problem *easy* is a
  good sign.
- **Transfer:** the "take the minimum, subtract, delete its
  consequences" loop is the same engine as reconstructing a set from
  its subset sums, and as Huffman-style multiset peeling. Practise it
  once and three interview problems collapse into one.
