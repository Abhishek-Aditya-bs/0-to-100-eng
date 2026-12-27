# 09. Binary Subsequences

> **CSES 2430** · [Task page](https://cses.fi/problemset/task/2430)
> **Difficulty** ★★★★★ · **Pattern** Stern-Brocot walk, reverse Euclid
> **LeetCode cousin** Distinct Subsequences II (940) — counting half only
> **Harness** BufferedReader is fine

---

## 1. The problem

Find a **minimum length** bit string that has exactly `n` distinct
subsequences. The empty subsequence does not count. Any minimal-length
answer is accepted.

**Input** — one integer `n`.

**Output** — one bit string that is a valid solution.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁶` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example**

```
Input      Output
6          101
```

`101` has exactly the six distinct subsequences `0`, `1`, `01`, `10`,
`11`, `101` — duplicates such as the two ways of picking `1` count once.
No string of length `2` reaches `6`, so `3` is minimal.

---

## 2. What is really being asked

**Classification first.** This looks like a string problem. It is a
**number theory walk**: every bit string is a path in the
**Stern-Brocot tree**, and finding the shortest string for a given `n`
is running the **Euclidean algorithm backwards**. Nothing about
substrings or DP over positions survives the reduction.

**Step one: the counting recurrence.** Let `A` be the number of
distinct subsequences ending in `0` and `B` the number ending in `1`.
Append a `0`: the subsequences ending in `0` become exactly
"(any old subsequence, or nothing) followed by `0`", so

```
append '0':   A ← A + B + 1        B unchanged
append '1':   B ← A + B + 1        A unchanged
answer     :   n = A + B
```

**Read it as:** appending a character rebuilds that character's bucket
from *everything seen so far plus the empty string*, and leaves the
other bucket alone.

- `A + B + 1` — the `+1` is the empty prefix, which turns into the
  one-character subsequence
- old subsequences ending in `0` are not lost when you append `0`: they
  are re-derivable, so the bucket is replaced, not added to

**Step two: shift by one and the arithmetic gets famous.** Put
`u = A + 1`, `v = B + 1`. Then the two moves become

```
append '0':  u ← u + v          append '1':  v ← u + v
start (u,v) = (1,1)             target  u + v = n + 2
```

That is exactly the **Stern-Brocot tree** — the machine that generates
every coprime pair. So the task is: among all coprime pairs `(u,v)` with
`u + v = n + 2`, find the one closest to the root, and print the path.

---

## 3. Brute force

**Idea one — enumerate strings.** Try every bit string of length
`1, 2, 3, …` and count its distinct subsequences with the recurrence
above until one hits `n`.

```
answers reach length ~29 for n = 10⁶
strings to test  = 2¹ + 2² + ... + 2²⁹ ≈ 10⁹
Java does ~10⁸ simple ops/s  ⇒  minutes  ⇒  TLE (limit 1.00 s)
```

**Idea two — BFS over states.** Forget the strings, explore the pairs:
start at `(0,0)`, push both moves, stop when `A + B = n`. Correct, and
it finds the minimum because BFS explores by length. But the state space
is every coprime pair with sum `≤ n + 2`:

```
pairs with u+v ≤ 10⁶ and gcd(u,v)=1  ≈ (3/π²)·(10⁶)² ≈ 3·10¹¹
```

**Read it as:** the BFS is exponentially better than enumerating strings
and still hopeless — it would need hundreds of gigabytes.

**The fix is to stop searching forward.** Going *backwards* from a
target pair there is **no choice at all**: if `u > v` the last move was
`0`, if `v > u` it was `1`. So each of the `~n/2` candidate targets has
exactly one path, and measuring it costs one Euclidean algorithm.

---

## 4. Optimal approach

The tree, with `n = u + v − 2` written under each node:

```
                   (1,1)  n=0   ""
                 0╱      ╲1
             (2,1)        (1,2)        n=1   "0"   "1"
            0╱   ╲1      0╱   ╲1
        (3,1) (2,3)  (3,2) (1,3)       n=2,3,3,2
                       0╱  ╲1
                  (5,2)    (3,5)  ← n = 3+5-2 = 6, depth 3
                                     path 1,0,1 → "101"
```

Targets with `u + v = 8`: `(1,7)` and `(7,1)` sit at depth `6`,
`(3,5)` and `(5,3)` at depth `3`, and `(2,6)`, `(4,4)`, `(6,2)` are not
coprime so they are not in the tree at all. Depth `3` wins.

**Why the backward walk is the continued fraction.** Undoing `u ← u+v`
means `u ← u − v`, so walking back from `(u,v)` is **subtractive
Euclid**. Doing it with division instead of repeated subtraction gives

```
steps(u,v) = (q₁ + q₂ + ... + q_k) − 1
```

**Read it as:** the depth of `(u,v)` is the sum of the quotients in the
continued fraction of `u/v`, minus one for the root itself.

- `qᵢ` — the quotients produced by `u %= v` / `v %= u`, i.e. how many
  identical moves in a row that stretch of the path makes
- the `−1` corrects for the last quotient overshooting `(1,1)` into
  `(gcd, 0)`

Numbered:

1. Set `tot = n + 2`.
2. For every `u` in `1 … tot/2`, let `v = tot − u` and run Euclid,
   summing quotients. If it ends at `gcd ≠ 1`, that pair is unreachable.
   Keep the cheapest `u`, and abandon a pair the moment its running
   total passes the best found so far.
3. Walk the winner back to `(1,1)` by subtraction, recording `0` when
   `u > v` and `1` when `v > u`.
4. Reverse the recorded characters — that is the string.

**Invariant.** After printing the first `k` characters, the pair
`(A+1, B+1)` for that prefix equals the depth-`k` node on the unique
root path of the chosen target, so the final string has exactly
`u + v − 2 = n` distinct subsequences.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

public class Main {

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        int n = Integer.parseInt(br.readLine().trim());
        int tot = n + 2;                // target of u + v

        int bestU = 1, best = Integer.MAX_VALUE;
        for (int u = 1; u <= tot / 2; u++) {
            int c = depth(u, tot - u, best);
            if (c >= 0 && c < best) { best = c; bestU = u; }
        }

        StringBuilder sb = new StringBuilder(best);
        int u = bestU, v = tot - bestU;
        while (u > 1 || v > 1) {        // unique path back to (1,1)
            if (u > v) { u -= v; sb.append('0'); }
            else       { v -= u; sb.append('1'); }
        }
        System.out.println(sb.reverse());
    }

    // depth of (u,v) in the Stern-Brocot tree, or -1 if the pair
    // is not coprime or is already worse than cap
    static int depth(int u, int v, int cap) {
        int c = 0;
        while (u > 0 && v > 0) {
            if (u >= v) { c += u / v; u %= v; }
            else        { c += v / u; v %= u; }
            if (c > cap) return -1;     // prune: cannot win any more
        }
        return u + v == 1 ? c - 1 : -1; // u+v is now the gcd
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Enumerate strings | `O(2^L · L)` | `O(L)` | 10⁹ strings — TLE |
| BFS over pairs | `O(n²)` | `O(n²)` | 3·10¹¹ states — MLE |
| Euclid per split | `O(n log n)` | `O(1)` | ~10⁷ divisions — AC |

The `log n` is the Euclid depth, averaging about `12` divisions per
split, and the `c > cap` prune cuts most splits off after one or two.
Output is a single line of fewer than 30 characters.

---

## 7. Gotchas

- **The empty subsequence is excluded**, which is exactly why the shift
  `u = A+1, v = B+1` (and the target `n + 2`, not `n`) is needed. Using
  `n` as the target is the single most common wrong answer here.
- **Non-coprime splits must be rejected, not rounded.** `(2,6)` sums to
  `8` but no bit string produces it; the `gcd ≠ 1` test is the guard.
- **`depth` returns quotient-sum minus one.** Forgetting the `−1` gives
  strings one character too long for every input, which still has the
  right subsequence count and still fails.
- **`n = 1` and `n = 2` are real inputs**: they produce `1` and `11`.
  A loop that starts at `u = 2` or assumes a two-character answer breaks
  immediately.
- **The prune must compare against `cap` before the `−1`.** Use
  `c > cap` (not `c >= cap`), or you discard a pair that ties and then
  lose the one that would have won by one step.
- No `long` needed anywhere: `tot ≤ 10⁶ + 2`, and quotient sums are
  bounded by `tot`.

---

## 8. Interview angle

- **The probe is the reduction, not the code.** Deriving
  `A ← A + B + 1` out loud, then saying "shift by one and this is
  `u ← u + v`, which is Stern-Brocot / Euclid", is the entire signal.
  The implementation afterwards is fifteen lines.
- **The expected follow-up: "why is the backward path unique?"** Because
  the last move increased the larger coordinate — the tree is a binary
  search tree on coprime pairs and every node has one parent.
- **The harder follow-up: worst case depth.** Consecutive Fibonacci
  numbers are the deepest pairs per sum, so the answer length is
  `Θ(log_φ n)` where `φ ≈ 1.618` — the same bound that makes Euclid
  fast, quoted from the other side.
- Transfers to LeetCode 940 (Distinct Subsequences II), which is the
  same recurrence over a 26-letter alphabet, and to any interview
  question that hides a continued fraction inside a construction.
