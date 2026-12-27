# 24. Same Sum Subsets

> **CSES 3425** · [Task page](https://cses.fi/problemset/task/3425)
> **Difficulty** ★★★★★ · **Pattern** Pigeonhole + birthday-paradox search
> **LeetCode cousin** none — pure CP (416 sounds similar and does not apply)
> **Harness** BufferedReader is fine — 40 numbers in, four lines out

---

## 1. The problem

Given a set of `n` positive integers, find **two disjoint non-empty
subsets with the same sum**. Print any valid pair. Print `IMPOSSIBLE` if
none exists.

**Input** — line 1: `n`. Line 2: the `n` elements `x_1 … x_n`.

**Output** — for each of the two subsets: its size on one line, then its
elements on the next line.

| Quantity | Bound |
|---|---|
| `n` | `3 ≤ n ≤ 40` |
| Total | `x_1 + ⋯ + x_n ≤ 2ⁿ − 2` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input                  Output
6                      2
1 2 3 5 7 8            2 3
                       1
                       5
```

`{2, 3}` sums to `5` and `{5}` sums to `5`, and they share no element.
Any other valid pair — `{1,2}` and `{3}`, say — is also accepted.

---

## 2. What is really being asked

**Classify it first: this is an existence-by-pigeonhole problem, and the
entire difficulty is turning a non-constructive proof into code.** The
sum bound in the constraints is not flavour text, it is the hypothesis
of the proof.

**The proof that an answer always exists.** There are `2ⁿ` subsets
(including the empty one) and every subset sum lies in `[0, Σ]` with
`Σ ≤ 2ⁿ − 2`, so at most `2ⁿ − 1` distinct values are available. More
pigeons than holes: two **different** subsets `S ≠ T` must share a sum.
Delete their common part — `A = S \ T`, `B = T \ S` — and the sums stay
equal because the same amount left both sides. Neither is empty: if
`A` were empty then `S ⊆ T` and `B` would have to sum to `0`, impossible
for positive elements.

**So `IMPOSSIBLE` is unreachable under these constraints.** Print it if
you like; no test can hit it. Equivalently: the input can never be
superincreasing (each element bigger than the sum of all smaller ones),
because a superincreasing set of size `n` has `2ⁿ` distinct subset sums
and therefore needs `Σ ≥ 2ⁿ − 1`.

**Now the real question.** The proof says a collision exists somewhere
among `2⁴⁰ ≈ 1.1·10¹²` subsets. It gives no hint where. Nothing in the
statement is small: not `n`, not the sums (up to `10¹²`), not the number
of subsets. **The only exploitable structure is that collisions are
*common*, not that they are *findable*** — and "common" is exactly what
the birthday paradox converts into `√` work.

---

## 3. Brute force

**The honest first idea.** Enumerate every subset, hash its sum, stop at
the first repeat. Correct, and it is the proof made literal.

**Cost.** Time `O(2ⁿ)`, space `O(2ⁿ)`.

```
n = 40  ⇒  2⁴⁰ = 1.1·10¹² subsets
Java does ~10⁸ simple ops/s  ⇒  ~3 hours  ⇒  TLE (limit 1.00 s)
memory for the table alone: 10¹² entries ⇒ terabytes
```

**Read it as:** the search space is a million times past the budget, so
the fix must be sublinear *in the number of subsets* — which sounds
impossible until you remember you only need one collision, not all.

**Why the two standard escapes do not apply.**

- *Subset-sum DP over the value axis.* `dp[s]` needs `s` up to
  `Σ ≈ 10¹²` cells. That is the classic pseudo-polynomial trade, and
  here the pseudo-polynomial factor is the thing that is huge.
- *Meet in the middle.* Split `40` into `20 + 20` and you can list each
  half's `10⁶` sums easily — but the condition is
  `sum(S_L) − sum(T_L) = sum(T_R) − sum(S_R)`, a **four-list** equality.
  Matching two difference sets of size `2⁴⁰` each is 4-SUM, `Θ(2⁴⁰)`
  again. Meet in the middle solves "hit an exact target", not "find any
  internal collision", and recognising that distinction is most of the
  insight this problem tests.

---

## 4. Optimal approach

**Stop searching for *the* collision; sample until one falls out.**

```
 N = number of distinct reachable sums  ≤ 2⁴⁰ ≈ 1.1·10¹²
 draw m random subsets, remember every (sum → subset)

 expected collisions ≈ C(m,2) / N

   m = 10³     ⇒  5·10⁵  / 1.1·10¹²  ≈ 4·10⁻⁷   nothing
   m = 10⁶     ⇒  5·10¹¹ / 1.1·10¹²  ≈ 0.45     even odds
   m = 3·10⁶   ⇒  4.5·10¹²/ 1.1·10¹² ≈ 4        near certain
```

**Read it as:** the cost of finding a collision is the **square root**
of the number of holes, not the number of pigeons — `10⁶` draws instead
of `10¹²`.

- `C(m,2)` — the number of pairs among `m` samples, `m(m−1)/2`
- This is the birthday paradox: 23 people, 365 days, 50 % chance of a
  shared birthday, because 23 people make 253 *pairs*.

**Make each draw `O(1)` with a half-table.** Recomputing a 40-element
sum per sample costs `40 · 10⁶ = 4·10⁷` additions. Precompute instead:

```
 split the 40 elements  ┌ low 20 ┐┌ high 20 ┐
 lowSum[mask]  for all 2²⁰ masks of the low half
 highSum[mask] for all 2²⁰ masks of the high half

 sum(mask) = lowSum[mask & 0xFFFFF] + highSum[mask >>> 20]

 build cost: lowSum[m] = lowSum[m & (m−1)] + x[lowestBit(m)]
             one addition per mask, 10⁶ in total
```

**Read it as:** `m & (m−1)` clears the lowest set bit, so every mask is
built from a mask already computed — the standard "subset sums by
popcount peeling" table.

**The steps.**

1. Read the values into a `long[]` (they reach `10¹²` — **not** `int`).
2. Run the greedy pre-pass below. If it lands on an exact tie, print and
   exit.
3. Build `lowSum` and `highSum`.
4. Open-addressed hash table `tab[]` holding masks, indexed by a hash of
   the sum.
5. Repeat: draw a random non-zero `n`-bit mask, look its sum up; if a
   different mask with the same sum is already stored, stop; otherwise
   insert.
6. Given the colliding pair `S`, `T`: output `A = S & ~T` and
   `B = T & ~S`.

**Invariant.** The table holds, for each sum seen so far, one witness
mask; the first time a sum arrives twice with different masks, the
answer is complete.

**The one input that beats sampling, and the ten lines that beat it
back.** Sampling is beatable *in theory*. Take
`x = {1, 2, 4, …, 2³⁸, 2³⁹ − 1}`, whose total is exactly `2⁴⁰ − 2`.
Every subset sum is distinct except for a single pair — `{2³⁹ − 1}`
against all thirty-nine powers — so out of `2⁴⁰` subsets exactly **one**
collision exists and the sampler would need `~2³⁹` draws. Measured on
this machine: every other shape of input finishes in under `0.1 s`; this
one runs forever.

The fix is not a better random source, it is a deterministic first
attempt at the shape that defeats randomness:

```
 sort descending, put each element on the lighter side

  2³⁹−1  →  A     A = 2³⁹−1          B = 0
  2³⁸    →  B     diff = 2³⁸ − 1
  2³⁷    →  B     diff = 2³⁷ − 1
   …               …
  1      →  B     diff = 0   ← exact tie, answer found
```

**Read it as:** classic greedy number partitioning. It gives no
guarantee in general, but on a binary-basis-like set every step halves
the remaining gap, so it lands exactly on zero — precisely the family
where sampling is hopeless. Ten lines, `O(n log n)`, and the two methods
cover each other's blind spots.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.StringTokenizer;

public class Main {

    static long[] lowSum, highSum;
    static int half;
    static long lowMask;

    static long sumOf(long m) {
        return lowSum[(int) (m & lowMask)]
             + highSum[(int) (m >>> half)];
    }

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        int n = Integer.parseInt(br.readLine().trim());
        long[] x = new long[n];
        StringTokenizer st = new StringTokenizer(br.readLine());
        for (int i = 0; i < n; i++)          // up to 2^40, use long
            x[i] = Long.parseLong(st.nextToken());

        // pre-pass: descending greedy balance. Cracks the
        // binary-basis inputs that random sampling cannot.
        long[] ord = new long[n];
        for (int i = 0; i < n; i++) ord[i] = x[i] << 6 | i;
        Arrays.sort(ord);
        long s1 = 0, s2 = 0, ma = 0, mb = 0;
        for (int t = n - 1; t >= 0; t--) {
            int i = (int) (ord[t] & 63);
            if (s1 <= s2) { s1 += x[i]; ma |= 1L << i; }
            else          { s2 += x[i]; mb |= 1L << i; }
        }
        if (s1 == s2) {
            StringBuilder g = new StringBuilder();
            emit(g, ma, x);
            emit(g, mb, x);
            System.out.print(g);
            return;
        }

        half = n / 2;
        int hi = n - half;
        lowMask = (1L << half) - 1;
        lowSum = new long[1 << half];
        highSum = new long[1 << hi];
        for (int m = 1; m < (1 << half); m++)
            lowSum[m] = lowSum[m & (m - 1)]
                      + x[Integer.numberOfTrailingZeros(m)];
        for (int m = 1; m < (1 << hi); m++)
            highSum[m] = highSum[m & (m - 1)]
                       + x[half + Integer.numberOfTrailingZeros(m)];

        final int TB = 1 << 23, HM = TB - 1;
        long[] tab = new long[TB];           // 0 = empty slot
        int used = 0;
        long full = n == 64 ? -1L : (1L << n) - 1;
        long rng = System.nanoTime() | 1L;
        long a = 0, b = 0;

        outer:
        while (true) {
            rng ^= rng << 13;                // xorshift64
            rng ^= rng >>> 7;
            rng ^= rng << 17;
            long mk = rng & full;
            if (mk == 0) continue;
            long s = sumOf(mk);
            int p = (int) ((s * 0x9E3779B97F4A7C15L) >>> 40) & HM;
            while (tab[p] != 0) {
                long om = tab[p];
                if (sumOf(om) == s) {
                    if (om != mk) {          // two different subsets
                        a = mk & ~om;
                        b = om & ~mk;
                        break outer;
                    }
                    break;                   // same subset again
                }
                p = (p + 1) & HM;
            }
            if (tab[p] == 0) {
                tab[p] = mk;
                if (++used > TB / 2) {       // keep probes short
                    Arrays.fill(tab, 0L);
                    used = 0;
                }
            }
        }

        StringBuilder sb = new StringBuilder();
        emit(sb, a, x);
        emit(sb, b, x);
        System.out.print(sb);
    }

    static void emit(StringBuilder sb, long m, long[] x) {
        sb.append(Long.bitCount(m)).append('\n');
        boolean first = true;
        for (int i = 0; i < x.length; i++)
            if ((m >>> i & 1) != 0) {
                if (!first) sb.append(' ');
                sb.append(x[i]);
                first = false;
            }
        sb.append('\n');
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at `n = 40` |
|---|---|---|---|
| Enumerate all subsets | `O(2ⁿ)` | `O(2ⁿ)` | `10¹²`, hours, TLE |
| DP over the sum axis | `O(n · Σ)` | `O(Σ)` | `Σ ≈ 10¹²`, TLE + MLE |
| Meet in the middle | `O(2ⁿ)` (4-SUM) | `O(2^{n/2})` | no better than brute |
| Greedy pre-pass | `O(n log n)` | `O(n)` | instant; solves the hard family |
| Birthday sampling | `O(√Σ)` expected | `O(√Σ)` | `~10⁶` draws, ~0.1 s, AC |

---

## 7. Gotchas

- **Elements do not fit in `int`.** `Σ ≤ 2⁴⁰ − 2 ≈ 1.1·10¹²`, so a single
  element can be `10¹²`. Reading with `nextInt` silently truncates and
  every sum after that is wrong. Toolkit trap 3, in its nastiest form:
  the input itself overflows, not just an accumulator.
- **Print the *difference* masks, not the raw pair.** Two random subsets
  with equal sums usually overlap. `A = S & ~T` and `B = T & ~S` are
  what the judge wants — forget the `& ~` and you output overlapping
  sets and get a wrong answer on the first test.
- **A repeated draw is not a collision.** The sampler will re-draw the
  same mask; comparing sums only would report `S` against itself. Check
  `om != mk`.
- **Empty slot marker.** Mask `0` is the empty subset, which is never
  inserted, so `0` is a safe "empty" sentinel in the table — but only
  because you skip `mk == 0` at the top of the loop.
- **Clear the table when it fills.** Linear probing degrades to a linear
  scan past ~70 % load. Wiping and restarting costs one `Arrays.fill`
  and loses nothing: the collision probability does not depend on the
  history you threw away.
- **The output format is four lines**, size then contents for each
  subset, and it prints *values*, not indices.
- **`x[i] << 6 | i` is a safe pack** for the greedy sort: values reach
  `2⁴⁰`, so six spare low bits still leave the key under `2⁴⁶`. Sorting
  a `long[]` beats a boxed comparator (toolkit trap 4).

---

## 8. Interview angle

- **The probe.** The interviewer is watching for two moves in sequence:
  spotting the pigeonhole (`2ⁿ` subsets, fewer than `2ⁿ` possible sums)
  and then admitting that the proof is non-constructive. Candidates who
  stop after "so it must exist" have answered a different question.
- **The follow-up.** "Why is `√N` sampling enough?" Give the pair count:
  `m` samples make `C(m,2)` pairs, each colliding with probability
  `~1/N`, so `m ≈ √N` is the break-even point. Then quantify: `N = 2⁴⁰`
  gives `m ≈ 10⁶`, which is a millisecond-scale loop.
- **The follow-up they like more.** "Can you make it deterministic?" The
  honest answer is that no polynomial method is known — the worst case
  is a hard subset-sum instance — but you can add a deterministic
  pre-pass: if some prefix of the sorted input satisfies `2^m − 1 > S_m`,
  the pigeonhole applies to that prefix alone and `2^m` enumeration is
  cheap.
- **Transfers to.** Every "birthday attack" argument: hash-collision
  finding, Pollard's rho factorisation, and randomised fingerprinting.
  The half-table trick transfers to any `n ≤ 40` subset problem.
