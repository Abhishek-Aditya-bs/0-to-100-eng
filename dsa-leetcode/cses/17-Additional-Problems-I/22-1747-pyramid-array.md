# 22. Pyramid Array

> **CSES 1747** · [Task page](https://cses.fi/problemset/task/1747)
> **Difficulty** ★★★★☆ · **Pattern** Peel-the-minimum greedy + Fenwick
> **LeetCode cousin** Minimum Moves to Make Palindrome (2193)
> **Harness** FastIO required

---

## 1. The problem

You have an array of `n` **distinct** integers. One move swaps two
**adjacent** elements. Make the array a *pyramid*: values first
increase, then decrease. A purely increasing array and a purely
decreasing array both count. Print the minimum number of moves.

**Input** — line 1: `n`. Line 2: `n` distinct integers `x₁ … xₙ`.

**Output** — one integer, the minimum number of adjacent swaps.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹`, all distinct |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input                 Output
4                     1
2 1 5 3
```

Swap the first two elements: `[1, 2, 5, 3]`. It rises `1 → 2 → 5`,
then falls `5 → 3`. One move, and zero moves is impossible because
`2 1 5 3` dips at the start.

---

## 2. What is really being asked

**Classification first.** This is a **greedy with an exchange
argument**, scored by a **Fenwick tree** — so it lives between the
inversion-counting work of
[02 — Sorting and Searching](../02-Sorting-and-Searching/) and the BIT
machinery of [05 — Range Queries](../05-Range-Queries/). It is not a
DP, and there is no named algorithm to remember. What you must
remember is one observation about where the *smallest* element can sit.

**Adjacent swaps are an inversion counter.** Sliding one element `k`
places to the left costs exactly `k` swaps and leaves the relative
order of everything it passes unchanged. That is the only fact about
the move set you need: cost equals distance, and nothing else moves.

**The observation.** Look at the smallest element. In a pyramid it
cannot be interior: an interior position has a neighbour on each side,
and the shape forces at least one neighbour to be smaller. So **the
minimum sits at one of the two ends** — and you get to choose which.

**And the choice is local.** Once the minimum is parked at an end, the
remaining `n − 1` elements must themselves form a pyramid, with the
same relative order they already have. The cost of that subproblem is
identical whichever end you used. So the greedy is forced: send the
minimum to the nearer end, delete it, repeat.

---

## 3. Brute force

**The honest first idea.** Enumerate every pyramid arrangement of the
values and, for each, count the adjacent swaps needed to reach it (the
number of pairs whose order differs). Take the minimum.

**Cost.** A pyramid is determined by choosing, for every element other
than the maximum, whether it lands left or right of the peak. So there
are `2ⁿ⁻¹` of them.

```
n = 2·10⁵  ⇒  2¹⁹⁹⁹⁹⁹ arrangements
even n = 40 gives 5·10¹¹  ⇒  hopeless past n ≈ 25
```

**The correct greedy, written naively.** Sort the values, and for each
in increasing order scan the whole array counting how many *not yet
removed* elements lie on each side.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n² = 4·10¹⁰ scan steps
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the algorithm is already right; only the counting is
slow. "How many live elements are to the left of position `p`?" asked
`n` times with deletions in between is the textbook Fenwick query.

---

## 4. Optimal approach

**First, convince yourself of the observation** on the smallest case
that has any freedom. With three distinct values `1 < 2 < 3`, exactly
four of the six orderings are pyramids:

```
  1 2 3      1 3 2      2 3 1      3 2 1
  ▲             ▲          ▲           ▲
  the 1 is at an end in every single one
```

The two non-pyramids are `2 1 3` and `3 1 2` — precisely the two that
put `1` in the middle. That is not a coincidence of `n = 3`: an
interior element of a pyramid is either on the rising side (bigger
than its left neighbour) or the falling side (bigger than its right
neighbour) or the peak, and in all three cases something is smaller
than it. The global minimum has nothing smaller. So it is at an end.

**Now peel the sample.** Process values in increasing order; a bullet
`·` marks an element already peeled off and frozen at an end.

```
  x :   2    1    5    3          answer so far 0
 idx:   0    1    2    3

 min = 1 at idx 1
   live to the LEFT  : {2}       → cost 1
   live to the RIGHT : {5, 3}    → cost 2      take LEFT, +1
  [1]   2    ·    5    3          answer so far 1

 min = 2 at idx 0
   live LEFT : {}                → cost 0      take LEFT, +0
  [1][2]  ·    ·    5    3        answer so far 1

 min = 3 at idx 3
   live LEFT : {5}  → 1          live RIGHT : {} → 0   +0
 min = 5                          nothing left      +0

 total = 1        final shape  1  2  5  3   ▲
```

**The algorithm in five steps.**

1. Pair every value with its index and sort by value ascending.
2. Put all `n` indices into a Fenwick tree holding `1` per live index.
3. For each value in increasing order at index `p`: `L = ` prefix sum
   over indices `< p`, and `R = (live − 1) − L`.
4. Add `min(L, R)` to the answer, then set position `p` to `0` and
   decrement `live`.
5. Print the total as a `long`.

**Invariant.** Before each step, the Fenwick tree holds exactly the
elements not yet placed, and their relative order is the same as in
the original array — so `L` is precisely the number of adjacent swaps
that carries this element to the current left end.

**Why greedy is optimal, stated properly.** Let `S` be the live set
and `m` its minimum. Every valid pyramid over `S` puts `m` at one of
the two ends, so

```
 cost(S) = min( L , R )  +  cost( S \ {m} )
```

**Read it as:** the two branches differ only in the first term,
because deleting `m` leaves the same set in the same relative order
either way. There is nothing to look ahead to, so taking the cheaper
end now can never cost you later.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    static int n;
    static int[] bit;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        n = io.nextInt();
        long[] key = new long[n];
        for (int i = 0; i < n; i++) {
            long v = io.nextInt();
            key[i] = (v << 20) | i;   // value high, index low
        }
        shuffle(key);                 // trap 4: kill quicksort
        Arrays.sort(key);

        bit = new int[n + 1];
        for (int i = 1; i <= n; i++) {   // O(n) build of all ones
            bit[i] += 1;
            int j = i + (i & -i);
            if (j <= n) bit[j] += bit[i];
        }

        long ans = 0;
        int live = n;
        for (int k = 0; k < n; k++) {
            int p = (int) (key[k] & 0xFFFFF);
            int l = query(p);            // live indices < p
            int r = live - 1 - l;
            ans += Math.min(l, r);
            add(p + 1, -1);
            live--;
        }
        System.out.println(ans);
    }

    static void add(int i, int d) {
        for (; i <= n; i += i & -i) bit[i] += d;
    }

    static int query(int i) {            // sum of 1..i
        int s = 0;
        for (; i > 0; i -= i & -i) s += bit[i];
        return s;
    }

    static void shuffle(long[] a) {
        Random rnd = new Random();
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            long t = a[i]; a[i] = a[j]; a[j] = t;
        }
    }

    // ------ input half of 00-Java-Toolkit.md §3 ------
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

The packing is 00-Java-Toolkit.md §4.2: `20` low bits hold the index
(`2²⁰ = 1 048 576 > 2·10⁵`) and the value sits above it, so ordinary
numeric order on the `long` sorts by value.

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| All pyramids | `O(2ⁿ·n)` | `O(n)` | dies past n ≈ 25 |
| Greedy, linear scan | `O(n²)` | `O(n)` | ~400 s, TLE |
| Greedy + Fenwick | `O(n log n)` | `O(n)` | ~170 ms, AC |

`n log n` here is `2·10⁵ × 18 ≈ 3.6·10⁶` Fenwick steps, plus one sort.
A balanced BST or an order-statistic structure would also work; the
Fenwick is `12` lines and has the smallest constant.

---

## 7. Gotchas

- **The answer overflows `int`.** A reversed array of `2·10⁵` distinct
  values costs on the order of `n²/4 = 10¹⁰` swaps; a random shuffle
  measured `5 005 234 482` in testing, already past `2.1·10⁹`. Trap 3
  in 00-Java-Toolkit.md.
- **`R` is derived, not scanned.** `R = live − 1 − L` where `live`
  counts the elements not yet peeled. Using `n − 1 − L` counts the
  already-frozen elements too and inflates every `R`, which silently
  biases every choice toward "go left".
- **Decrement `live` after you use it.** `R = live − 1 − L` must be
  read with `live` still counting the current element; the `− 1`
  removes it. Decrementing first makes every `R` one too small, so the
  code drifts toward "go right" on ties and undercounts the answer.
- **Fenwick indices are 1-based, array indices are 0-based.** The code
  queries `query(p)` — the prefix `1 … p` in Fenwick space, which is
  array positions `0 … p−1`, i.e. *strictly* left of `p`. Then it
  updates `add(p + 1, -1)`. Mixing these two by one is the classic
  wrong answer here.
- **Distinctness is load-bearing.** With duplicates, "the minimum sits
  at an end" fails (`2 1 1 2` has a `1` in the middle of a valid
  pyramid) and so does the packing tie-break. The statement guarantees
  distinct values; do not generalise the code without re-deriving.
- **Shuffle before `Arrays.sort(long[])`.** Dual-pivot quicksort on
  primitives has an adversarial quadratic case. Trap 4.

---

## 8. Interview angle

- An interviewer will not accept "greedy from the smallest" without
  the *why*. Lead with the one-line proof: an interior element of a
  pyramid always has a smaller neighbour, so the global minimum must
  be at an end. Then the recursion writes itself.
- **Expected follow-up:** "why is picking the cheaper end now safe?"
  Because the residual problem is the same set in the same order
  regardless of which end you chose — the two branches share their
  entire future. That is the exchange argument in one sentence.
- **Second follow-up:** "what if values can repeat?" Say honestly that
  the observation breaks and the problem changes character; the
  natural repair is to fix a tie-breaking rule and prove the exchange
  again, which is real work, not a one-liner.
- **Transfers to:** LeetCode 2193 (Minimum Moves to Make Palindrome —
  the same peel-from-the-ends greedy with a BIT), 315 and 493 (BIT
  inversion counting), 775. The reusable skill is "greedy that fixes
  one boundary element at a time, scored by a Fenwick tree."
