# 27. Sum of Four Values

> **CSES 1642** · [Task page](https://cses.fi/problemset/task/1642)
> **Difficulty** ★★★☆☆ · **Pattern** Hash every pair sum, meet in middle
> **LeetCode cousin** 4Sum — LC 18 · 4Sum II — LC 454
> **Harness** BufferedReader is fine

## 1. The problem

Given an array of `n` integers, find four values at **distinct
positions** whose sum is exactly `x`.

**Input.** First line: `n` and `x`. Second line: `n` integers `a₁ … aₙ`.

**Output.** Four integers — the 1-based positions. Any valid quadruple
is accepted. If none exists, print `IMPOSSIBLE`.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 1000` |
| `x`, `aᵢ` | `1 ≤ x, aᵢ ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
8 15
3 2 5 8 1 3 2 3

Output:
2 4 6 7
```

Positions `2, 4, 6, 7` hold `2, 8, 3, 2`, and `2 + 8 + 3 + 2 = 15`.
The judge is a special checker: `1 2 4 7` (values `3, 2, 8, 2`) is an
equally correct answer, and the reference solution below prints that.

## 2. What is really being asked

**`n` dropped from 5000 to 1000, and that is the entire hint.** The
previous problem, Sum of Three Values, allowed `n = 5000` because it
wanted `O(n²)`. This one allows only `n = 1000` — so it still wants
`O(n²)`, but now `O(n²)` has to cover *four* choices instead of three.

**Split the quadruple down the middle.** Four indices `i < j < c < d`
are two pairs: a left pair `(i, j)` and a right pair `(c, d)`. If you
already know the sum of every left pair, then for each right pair you
just look up `x − a[c] − a[d]`. That is meet-in-the-middle, and the
number of pairs is `n(n−1)/2 ≈ 5·10⁵` — small enough to store.

**Hash maps make distinctness the hard part, not the sums.** A naive
"put every pair sum in a map, then probe every pair" happily returns
two pairs that share an index. The fix is not a filter after the fact;
it is an ordering discipline that makes overlap impossible by
construction. That discipline is the actual content of this problem.

## 3. Brute force

**The honest first idea.** Four nested loops over `i < j < c < d`.

**Cost.** Time `O(n⁴)`, space `O(1)`.

```
n = 1000  ⇒  n⁴/24 = 4.2·10¹⁰ additions
Java does ~10⁸ simple ops/s  ⇒  ~420 s  ⇒  TLE (limit 1.00 s)
```

**The 3Sum upgrade, still too slow.** Sort, fix `i` and `j`, then run a
two-pointer sweep for the remaining pair — the technique from problem
26 with one extra fixed index.

```
pairs (i, j): n²/2 = 5·10⁵ , each with an O(n) sweep
⇒ 5·10⁸ operations  ⇒  ~5 s  ⇒  TLE
```

Five seconds is the frustrating kind of failure: correct, idiomatic,
and 5× over. The gap is exactly one factor of `n`, which is what
replacing a linear sweep by a hash lookup buys you.

## 4. Optimal approach

**The shape.** Sweep a divider `c` left to right. Everything strictly
left of `c` lives in a hash map of pair sums; `c` and a partner `d` to
its right are probed live.

```
  ┌──────────────────────────┬───┬──────────────────┐
  │ every pair (i, j) with    │ c │ d ranges over    │
  │ j < c is already in the   │   │ c+1 … n−1        │
  │ map: sum → (i, j)         │   │                  │
  └──────────────────────────┴───┴──────────────────┘
        ▲ grown incrementally         ▲ probe the map for
          on entering c we insert       need = x − a[c] − a[d]
          every pair ending at c−1
```

**Read it as:** the map only ever contains pairs whose *both* indices
are smaller than `c`, and the live pair uses `c` and something larger
than `c`. The four indices satisfy `i < j < c < d` automatically, so
they are distinct without a single check.

**Worked trace on the sample** (`x = 15`, 0-based
`a = [3,2,5,8,1,3,2,3]`):

```
c = 2 : insert (0,1) → sum 5.            map = {5:(0,1)}
        probe d = 3..7 with a[2]=5:
        needs 2, 9, 7, 8, 7 — none present.
c = 3 : insert (0,2)→8, (1,2)→7.  map = {5,8,7}
        d = 4 : need = 15 − 8 − 1 = 6  ✗
        d = 5 : need = 15 − 8 − 3 = 4  ✗
        d = 6 : need = 15 − 8 − 2 = 5  ✓ → (0,1)
        answer indices 0,1,3,6 → print 1 2 4 7
```

Check: `3 + 2 + 8 + 2 = 15` ✓.

**Why every quadruple is reachable.** Take any solution `i<j<c<d`. On
entering outer step `c` the map holds all pairs ending at
`1, 2, …, c−1`, which is all pairs with both indices below `c` — so
`(i, j)` is there. The inner loop visits every `d > c`, so it visits
this one. Nothing is missed. ∎

**The steps.**

1. Read the array into a plain `int[]`.
2. For `c = 2 … n−1`:
   insert every pair `(i, c−1)` with `i < c−1` as `sum → (i, c−1)`.
3. For each `d = c+1 … n−1`, compute `need = x − a[c] − a[d]` and look
   it up. On a hit, print the stored pair's positions plus `c` and `d`,
   all `+1`, and stop.
4. If the sweep ends, print `IMPOSSIBLE`.

**Invariant.** Entering iteration `c`, the map is exactly
`{ a[i]+a[j] : 0 ≤ i < j < c }`, mapping each sum to one representative
pair. Only the first pair per sum is kept — any representative works,
because every stored pair already satisfies `j < c`.

**Why a hand-rolled map.** `HashMap<Long,Integer>` would do `10⁶`
boxed operations and allocate `5·10⁵` `Long` objects — toolkit trap 6,
and roughly a 10× slowdown. A flat open-addressing table over
`long[]` + `int[]` with linear probing keeps everything primitive:

```
capacity 2²¹ = 2 097 152 slots , at most 5·10⁵ keys
load factor = 0.24 ⇒ probe chains stay ~1 slot long
memory = 16 MB (keys) + 8 MB (values) = 24 MB of 512 MB
```

**Read it as:** trading 24 MB of flat arrays for the elimination of
half a million object allocations — a deliberate space-for-time swap
that the memory limit comfortably affords.

- `2²¹` — the table size, a power of two so the wrap is a bitmask
- load factor — keys divided by slots; below `0.5` linear probing is
  effectively `O(1)`

Empty slots are marked by key `0`, which is safe because every `aᵢ ≥ 1`
makes every real pair sum at least `2`.

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.StringTokenizer;

public class Main {

    static final int CAP = 1 << 21;      // 2,097,152 slots
    static final int MASK = CAP - 1;
    static final long MIX = 0x9E3779B97F4A7C15L;
    static long[] key = new long[CAP];   // 0 means empty
    static int[] val = new int[CAP];     // packed (i<<16)|j

    static int slot(long k) {
        return (int) ((k * MIX) >>> 43) & MASK;
    }

    static void put(long k, int v) {
        int i = slot(k);
        while (key[i] != 0) {
            if (key[i] == k) return;     // keep first pair seen
            i = (i + 1) & MASK;
        }
        key[i] = k;
        val[i] = v;
    }

    static int get(long k) {
        int i = slot(k);
        while (key[i] != 0) {
            if (key[i] == k) return val[i];
            i = (i + 1) & MASK;
        }
        return -1;
    }

    public static void main(String[] args) throws IOException {
        int n = nextInt();
        long x = nextInt();
        int[] a = new int[n];
        for (int i = 0; i < n; i++) a[i] = nextInt();

        for (int c = 2; c < n; c++) {
            // all pairs ending at c-1 become usable now
            for (int i = 0; i < c - 1; i++) {
                put((long) a[i] + a[c - 1], (i << 16) | (c - 1));
            }
            for (int d = c + 1; d < n; d++) {
                long need = x - a[c] - a[d];
                if (need < 2) continue;  // min pair sum is 1+1
                int p = get(need);
                if (p >= 0) {
                    System.out.println((p >>> 16) + 1 + " "
                            + ((p & 0xFFFF) + 1) + " "
                            + (c + 1) + " " + (d + 1));
                    return;
                }
            }
        }
        System.out.println("IMPOSSIBLE");
    }

    static BufferedReader br = new BufferedReader(
            new InputStreamReader(System.in));
    static StringTokenizer st = new StringTokenizer("");

    static int nextInt() throws IOException {
        while (!st.hasMoreTokens()) {
            st = new StringTokenizer(br.readLine());
        }
        return Integer.parseInt(st.nextToken());
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at n = 1000 |
|---|---|---|---|
| Four nested loops | `O(n⁴)` | `O(1)` | ~420 s, TLE |
| Fix 2 + two pointers | `O(n³)` | `O(n)` | ~5 s, TLE |
| Pair map, `HashMap` | `O(n²)` boxed | `O(n²)` | ~1 s, risky |
| Pair map, flat arrays | `O(n²)` | `O(n²)` | ~0.1 s, clean AC |

## 7. Gotchas

- **Overlapping indices is the bug that defines this problem.** A map
  built over *all* pairs will happily match `(2,5)` against `(5,7)`.
  The `c`-sweep insertion order is what makes `i < j < c < d` hold by
  construction — do not replace it with a post-hoc "are they
  different?" check, which silently misses valid answers.
- **`x - a[c] - a[d]` must be computed in `long`.** Two values at `10⁹`
  already reach `2·10⁹`, past `Integer.MAX_VALUE = 2 147 483 647`
  (trap 3). Declare `x` as `long` so the whole expression widens.
- **Empty-slot sentinel `0` is only safe because `aᵢ ≥ 1`.** If the
  statement ever allowed `0` or negatives, switch to `Long.MIN_VALUE`
  as the sentinel or carry a separate `boolean[] used`.
- **`(i << 16) | j` needs `n ≤ 65535`.** At `n = 1000` there is ample
  room, but the packing silently corrupts if you reuse this snippet at
  a larger `n`. Keep the assumption written next to the code.
- **`n < 4` must print `IMPOSSIBLE`.** With `n = 3` the outer loop runs
  once at `c = 2` and the inner `d` loop never starts, so the fall-
  through fires. With `n ≤ 2` the outer loop never runs at all.
- **Any valid quadruple passes.** Your output will usually differ from
  the sample. Check your answer with a script rather than `diff`.

## 8. Interview angle

- **What is probed:** meet-in-the-middle, and whether you can enforce
  disjointness *structurally*. Candidates who say "I'll hash all pairs"
  and stop get pushed until they hit the overlap bug; the ones who
  volunteer the sweep ordering unprompted are the ones who have really
  done it before.
- **The follow-up they always ask:** "what if you must return *all*
  quadruples, deduplicated?" Now the map stores a list per sum, the
  output can be `Θ(n⁴)` in size, and dedup needs sorted values plus
  skip-equal logic — this is LC 18 in full, and it is a different,
  fiddlier problem.
- **The second follow-up:** "four *different arrays*, one element from
  each." That is LC 454 4Sum II, and it is strictly easier — hash all
  `A×B` sums, probe all `C×D` sums, no distinctness worry at all.
  Being able to say *why* it is easier is the point.
- **Transfers to:** LC 18 4Sum, LC 454 4Sum II, LC 1755 Closest Subsequence
  Sum (subset-sum meet-in-the-middle), and CSES Meet in the Middle
  (1628), the same halving idea applied to subsets instead of pairs.
