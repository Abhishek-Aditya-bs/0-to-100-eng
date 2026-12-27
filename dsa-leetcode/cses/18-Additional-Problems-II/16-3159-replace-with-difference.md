# 16. Replace with Difference

> **CSES 3159** · [Task page](https://cses.fi/problemset/task/3159)
> **Difficulty** ★★★★☆ · **Pattern** Equal-sum partition + constructive pairing
> **LeetCode cousin** Partition Equal Subset Sum (416) / Last Stone Weight II (1049)
> **Harness** BufferedReader is fine

## 1. The problem

You have an array of `n` integers. One **operation** removes two of
them, `a` and `b`, and puts `|a − b|` back. After exactly `n − 1`
operations one number is left. Choose the operations so that the last
number is `0`, and **print the operations**. If no sequence works,
print `-1`.

**Input.** First line `n`. Second line the `n` values `x_1 … x_n`.

**Output.** `n − 1` lines, each the two numbers chosen for that
operation. *"You can print any valid solution."* If no solution exists,
print only `-1`.

| Symbol | Meaning | Range |
|---|---|---|
| `n` | array length | `2 ≤ n ≤ 1000` |
| `x_i` | the values | `1 ≤ x_i ≤ 1000` |

**Example**

```
Input                 A valid output
5                     4 1
2 7 4 12 1            3 12
                      7 9
                      2 2
```

Trace it: `[2,7,4,12,1] → [2,7,12,3] → [2,7,9] → [2,2] → [0]`. The
official sample prints a different four lines; both are accepted.

## 2. What is really being asked

**The costume: a sequence of merges. The object underneath: signs.**
Because `|a − b| = ±(a − b)`, every number alive at any moment is
`Σ ε_i x_i` over some sub-multiset of the originals, with each
`ε_i ∈ {+1, −1}`, and those sub-multisets tile the original array. Do
the induction once and it is obvious: a fresh `x_i` is `+x_i`, and a
merge of two such combinations is again one.

**So finishing at `0` means `Σ ε_i x_i = 0` over the whole array.**
Split the indices by the sign they ended up with: the plus group and
the minus group have equal sums. Neither can be empty, since all
`x_i ≥ 1`.

**Therefore the answer exists if and only if the multiset can be cut
into two parts of equal sum** — this is the partition problem, LC 416,
wearing a merge story. The sum must be even, and half the sum must be a
reachable subset sum.

**And the converse is constructive.** Given the two piles you can
always finish: take one number from each pile and give the difference
back to the pile whose number was larger. That keeps the two pile sums
equal, which is the whole trick.

## 3. Brute force

**The honest first idea.** Search over operation sequences: pick an
unordered pair, replace, recurse.

**Cost.** At size `k` there are `C(k,2)` pairs, so the tree has

```
Π (k choose 2) for k = n .. 2   =  n! · (n-1)! / 2^(n-1)
n = 12  ⇒  already ≈ 10¹⁷ leaves
Java does ~10⁸ simple ops/s  ⇒  TLE by n ≈ 13, and n goes to 1000
```

**The tempting shortcut that is wrong.** "Sum even ⇒ possible." No:
`[1, 3]` has sum `4`, but the only operation gives `2`. Parity is
necessary, not sufficient — you also need the halves to be *realisable*
as a subset sum. That is the gap between a one-line check and a DP.

**The second tempting shortcut.** "Always merge the two largest"
— the Last Stone Weight (LC 1046) reflex. Smallest counterexample:

```
x = [2, 2, 2, 3, 3]        sum 12, partition {3,3} | {2,2,2}
greedy: 3,3 → 0 | 2,2 → 0 | 2,0 → 2 | 2,0 → 2   ends at 2
```

A valid answer exists and the greedy misses it, because it burned the
two `3`s against each other when the partition needed them together.
You cannot see that locally. Do the DP.

## 4. Optimal approach

### 4a. Feasibility — subset sum by bitset

Let `S = Σ x_i`. If `S` is odd, print `-1`. Otherwise target
`T = S / 2` and ask whether some subset sums to `T`.

`S ≤ 1000 · 1000 = 10⁶`, so `T ≤ 5·10⁵`. Keep the reachable sums as a
**bitset in a `long[]`**: bit `j` set means "sum `j` is reachable".
Adding item `v` is one shift and one OR:

```
reach |= reach << v
```

**Read it as:** every sum you could already make, plus `v`, is now also
makeable.

- `reach` — `⌈T/64⌉ + 1` words of 64 bits each
- the shift is `v` bits, so it straddles words: `ws = v >> 6` whole
  words plus `bs = v & 63` bits

`1000` items × `7813` words ≈ `1.6·10⁷` word operations. Milliseconds.

**Reconstruction without a 2-D table.** Instead of storing a row per
item (that is `1000 × 7813` longs ≈ 62 MB), record for every sum the
**first** item that made it reachable:

```
new = (reach << v) AND NOT reach      // sums born this round
for each set bit p of new:  from[p] = i
```

Because `p` was born when item `i` was added, `p − x_i` was reachable
*before* `i`, so `from[p − x_i] < i`. Walking `T → T − x_{from[T]} → …`
therefore visits strictly decreasing item indices and never reuses one.
Total cost of the bit walk is `O(T)` across the whole run, because each
sum is born at most once.

### 4b. Construction — the two-pile dance

Split the array into pile `A` (the reconstructed subset) and pile `B`
(the rest); both sum to `T`. Then repeat: pop one value from each pile,
print them, and push `|difference|` onto the pile whose value was
larger.

```
 A = [2, 7, 4]   sum 13      B = [12, 1]   sum 13
 pop 4 and 1 → 3, the 4 was bigger, so 3 goes back to A
 A = [2, 7, 3]   sum 12      B = [12]      sum 12
 pop 3 and 12 → 9, 12 was bigger, so 9 goes to B
 A = [2, 7]      sum  9      B = [9]       sum  9
 pop 7 and 9 → 2 → B
 A = [2]         sum  2      B = [2]       sum  2
 pop 2 and 2 → 0 → B
 A = []          sum  0      B = [0]
```

**Why the sums stay equal.** If `a > b` you remove `a` from `A` and put
`a − b` back, so `A` drops by `b`; `B` drops by `b` too. Symmetric the
other way. The invariant `sum(A) = sum(B)` is exactly what makes the
ending work.

**Why it ends at zero.** Every operation removes one element from each
pile and returns one, so the total count falls by exactly one and one
pile eventually empties. Its sum is then `0`, so by the invariant the
other pile's sum is `0` too — and since values are never negative,
every survivor is `0`. Pair those off (`|0 − 0| = 0`) until one number
is left.

**Invariant.** At every moment `sum(A) = sum(B)`, and the total element
count has fallen by exactly one per printed line — giving precisely
`n − 1` lines.

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.StreamTokenizer;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        StreamTokenizer in = new StreamTokenizer(
                new BufferedReader(new InputStreamReader(System.in)));
        in.nextToken();
        int n = (int) in.nval;
        int[] x = new int[n];
        int sum = 0;
        for (int i = 0; i < n; i++) {
            in.nextToken();
            x[i] = (int) in.nval;
            sum += x[i];
        }
        if ((sum & 1) == 1) { System.out.println(-1); return; }

        int t = sum / 2, w = (t >> 6) + 1;
        long[] reach = new long[w], tmp = new long[w];
        int[] from = new int[t + 1];
        Arrays.fill(from, -1);
        reach[0] = 1L;                       // sum 0 is reachable
        for (int i = 0; i < n; i++) {
            int v = x[i];
            if (v > t) continue;
            int ws = v >> 6, bs = v & 63;
            for (int j = w - 1; j >= ws; j--) {
                long lo = reach[j - ws] << bs;
                long hi = (bs > 0 && j - ws - 1 >= 0)
                        ? (reach[j - ws - 1] >>> (64 - bs)) : 0L;
                tmp[j] = lo | hi;
            }
            for (int j = 0; j < ws; j++) tmp[j] = 0L;
            for (int j = 0; j < w; j++) {
                long nb = tmp[j] & ~reach[j];   // sums new this round
                reach[j] |= tmp[j];
                while (nb != 0) {
                    int p = (j << 6) | Long.numberOfTrailingZeros(nb);
                    nb &= nb - 1;
                    if (p <= t) from[p] = i;
                }
            }
        }
        if (from[t] < 0) { System.out.println(-1); return; }

        boolean[] side = new boolean[n];
        for (int j = t; j > 0; ) {
            int i = from[j]; side[i] = true; j -= x[i];
        }

        int[] a = new int[n], b = new int[n];
        int ap = 0, bp = 0;
        for (int i = 0; i < n; i++) {
            if (side[i]) a[ap++] = x[i]; else b[bp++] = x[i];
        }
        StringBuilder sb = new StringBuilder();
        while (ap > 0 && bp > 0) {     // sums of a and b stay equal
            int p = a[--ap], q = b[--bp];
            sb.append(p).append(' ').append(q).append('\n');
            int d = p - q;
            if (d > 0) a[ap++] = d; else b[bp++] = -d;
        }
        int[] l = ap > 0 ? a : b;            // survivors are all zero
        int lp = ap > 0 ? ap : bp;
        while (lp > 1) {
            int p = l[--lp], q = l[--lp];
            sb.append(p).append(' ').append(q).append('\n');
            l[lp++] = Math.abs(p - q);
        }
        System.out.print(sb);
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at n = 1000 |
|---|---|---|---|
| Search all operation orders | `≈ n!·(n−1)!/2ⁿ` | `O(n)` | dead by `n ≈ 13` |
| 2-D boolean subset-sum DP | `O(nS)` | `O(nS)` bits | ~62 MB, sloppy |
| Bitset DP + `from[]` walk | `O(nS/64 + S)` | `O(S)` | ~80 ms, AC |

## 7. Gotchas

- **Odd sum is `-1`, but even sum is not automatically yes.** `[1, 3]`
  is the two-element counterexample that catches a parity-only check.
- **`>>> (64 − bs)` explodes when `bs == 0`.** Java masks shift counts
  mod 64, so `x >>> 64` is `x`, not `0`, and the bitset silently
  duplicates a whole word. Guard with `bs > 0`.
- **Skip items with `x_i > t`.** They can never be in the half you are
  building, and shifting past the end of the array is wasted work.
- **Print exactly `n − 1` lines.** The zero-mopping loop at the end is
  not optional — without it you emit fewer lines and get a wrong
  answer even though the maths was right.
- **`-1` is the entire output** when infeasible: no operations after it.

## 8. Interview angle

- The whole interview is the sentence **"`|a − b|` means the final
  value is a signed sum, so reaching `0` is exactly an equal-sum
  partition."** Say that and the problem is over; miss it and you will
  hand-wave greedies for twenty minutes.
- The follow-up is **"and if you cannot reach `0`, what is the
  smallest value you can reach?"** — that is Last Stone Weight II
  (LC 1049): take the subset sum closest to `S/2` and answer
  `S − 2·best`. Same DP, different read-off.
- Transfers to Partition Equal Subset Sum (416), Target Sum (494) —
  literally the sign formulation — and Tallest Billboard (956).
