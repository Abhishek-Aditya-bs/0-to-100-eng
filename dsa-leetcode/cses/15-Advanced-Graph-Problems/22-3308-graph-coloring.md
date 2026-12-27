# 22. Graph Coloring

> **CSES 3308** · [Task page](https://cses.fi/problemset/task/3308)
> **Difficulty** ★★★★☆ · **Pattern** chromatic number by submask DP
> **LeetCode cousin** LC 1125 *Smallest Sufficient Team* (set cover by masks)
> **Harness** BufferedReader is fine

## 1. The problem

Given a simple undirected graph, colour every node so that no edge joins two
nodes of the same colour, using **as few colours as possible**. Print the
number of colours and one valid colouring.

**Input.** First line `n` and `m`; then `m` lines `a b`, an edge `a — b`.

**Output.** First `k`, the minimum number of colours; then `n` integers
`c₁ … cₙ` with `1 ≤ cᵢ ≤ k`. Any optimal colouring is accepted.

| Quantity | Bound |
|---|---|
| `n` (nodes) | `1 ≤ n ≤ 16` |
| `m` (edges) | `0 ≤ m ≤ n(n−1)/2` |
| Graph | simple: no self-loops, no repeats |
| Time limit | 1.00 s |

**Example**

```
Input                    Output
4 4                      2
1 2                      1 2 1 2
2 3
3 4
4 1
```

The 4-cycle is bipartite, so two colours suffice; one colour cannot work
because the graph has an edge.

## 2. What is really being asked

**`n ≤ 16` is the statement shouting at you.** Nothing else in this problem set
has a bound that small. It is there because the quantity being asked for — the
**chromatic number** — is NP-hard: deciding 3-colourability is one of Karp's
original 21 NP-complete problems. So an exponential algorithm is not a failure
of imagination here, it is the intended answer, and the only question is *which*
exponential.

**Rephrase colouring as covering.** A colour class is a set of nodes sharing
one colour, and it must contain no edge — it is an **independent set**. So:

```
chromatic number = fewest independent sets whose union is all nodes
```

**Read it as:** colouring is exact set cover, where the allowed sets are
exactly the independent sets of the graph.

- independent set — a node set with no edge between any two of its members
- "union is all nodes" — the classes may overlap in principle, but an optimal
  cover can always be trimmed to a partition, so overlap never helps

**Two ideas compose here.** One `2ⁿ` pass marks which of the `65 536` subsets
are independent; then a **subset DP over submasks** solves the cover, reusing
the answer for every subset of nodes exactly once.

## 3. Brute force

**The honest first idea.** Try `k = 1, 2, 3, …` and, for each, test every
assignment of `k` colours to `n` nodes.

**Cost.** `kⁿ` assignments at the top, and `n` edge checks each.

```
k = n = 16  ⇒  16¹⁶ = 1.8·10¹⁹ assignments
Java does ~10⁸ simple ops/s  ⇒  ~6 000 years  ⇒  TLE
```

**Deduplicating colour names helps and is still hopeless.** Colour names do not
matter, so you are really enumerating *partitions* of 16 nodes: the Bell number
`B₁₆ ≈ 1.05·10¹⁰`. A hundred seconds at best, and that is before checking each
one.

**Greedy is fast and wrong.** Colouring nodes in some order with the smallest
free colour (Welsh–Powell and friends) gives an upper bound, never a minimum.
On the 6-node crown graph — `1–5, 1–6, 2–4, 2–6, 3–4, 3–5`, bipartite with
parts `{1,2,3}` and `{4,5,6}`, so `k = 2` — the order `1,4,2,5,3,6` walks
greedy straight into 3 colours: 1 and 4 are not adjacent and both take
colour 1, then 2 and 5 take colour 2, and 3 and 6 are forced to colour 3.
Sorted order happens to give 2 here, which is exactly the trap: a greedy that
is *usually* right is the answer CSES rejects.

## 4. Optimal approach

**Step 1 — which subsets are independent?** Build `ind[]` over all `2ⁿ` masks
with a one-line recurrence instead of re-scanning edges:

```
v    = lowest set node of s
rest = s without v
ind[s] = ind[rest]  AND  (adj[v] AND rest) = 0
```

**Read it as:** a set is independent when the set minus its lowest node is
independent *and* that lowest node has no neighbour among the rest.

- `adj[v]` — a 16-bit mask of `v`'s neighbours
- `rest` — `s & (s - 1)`, the standard "clear the lowest set bit" idiom

**Step 2 — cover by DP over subsets.** Let `dp[s]` be the fewest colours that
colour the node set `s`. Peel one colour class off at a time:

```
dp[0] = 0
dp[s] = 1 + min over independent t ⊆ s of dp[s \ t]
```

**Read it as:** to colour `s`, hand one independent subset a fresh colour and
recurse on what is left.

- `t` — the colour class being handed out; it must be independent
- `s \ t` — the remaining nodes, a strictly smaller mask, so the DP is acyclic

**Step 3 — pin the lowest node (this is the halving).** The lowest node of `s`
gets *some* colour, so there is always an optimal `t` containing it. Forcing
`t ⊇ {low}` loses nothing and halves the enumeration:

```
Σ over masks s of 2^|s|  =  Σ_k C(n,k)·2^k  =  3ⁿ
n = 16  ⇒  3¹⁶ = 43 046 721 submask steps
pinning the lowest node    ⇒  ~2.2·10⁷ steps  ⇒  ~0.09 s
```

**Read it as:** iterating every submask of every mask costs `3ⁿ`, not `4ⁿ` —
each node is in `t`, in `s` but not `t`, or outside `s`, so the total is three
choices per node.

- `C(n,k)` — the `C(16,k)` masks with exactly `k` nodes
- `2^|s|` — the submasks of one mask of size `|s|`

**Step 4 — rebuild the colouring.** Store `pick[s]`, the class that achieved
the minimum, then unwind from the full mask:

```
 s = 1111 (all four nodes)     pick = 0101 = {1,3}  -> colour 1
 s = 1010 = {2,4}              pick = 1010 = {2,4}  -> colour 2
 s = 0000                      stop,  k = dp[1111] = 2

   node:   1    2    3    4
   colour: 1    2    1    2      matches the sample output
```

**Invariant.** When the loop reaches mask `s`, every proper subset of `s`
already holds its final optimum, so the single scan of `s`'s submasks is
enough — no state is ever revisited.

**The other exponential, for reference.** Björklund–Husfeldt–Koivisto compute
the chromatic number in `O(2ⁿ · n)` by inclusion–exclusion over the number of
ways to cover with `k` independent sets. Asymptotically better, but it counts
rather than constructs, so recovering an actual colouring costs extra work.
At `n = 16` the `3ⁿ` DP wins on simplicity and hands you `pick[]` for free.

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.StringTokenizer;

public class Main {

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        StringTokenizer st = new StringTokenizer(br.readLine());
        int n = Integer.parseInt(st.nextToken());
        int m = Integer.parseInt(st.nextToken());
        int[] adj = new int[n];        // adj[v] = neighbour mask
        for (int i = 0; i < m; i++) {
            st = new StringTokenizer(br.readLine());
            int a = Integer.parseInt(st.nextToken()) - 1;
            int b = Integer.parseInt(st.nextToken()) - 1;
            adj[a] |= 1 << b;
            adj[b] |= 1 << a;
        }
        int full = (1 << n) - 1;

        boolean[] ind = new boolean[1 << n];  // independent set?
        ind[0] = true;
        for (int s = 1; s <= full; s++) {
            int v = Integer.numberOfTrailingZeros(s);
            int rest = s & (s - 1);       // s minus its lowest bit
            ind[s] = ind[rest] && (adj[v] & rest) == 0;
        }

        int[] dp = new int[1 << n];           // fewest colours for s
        int[] pick = new int[1 << n];         // colour class chosen
        Arrays.fill(dp, Integer.MAX_VALUE);
        dp[0] = 0;
        for (int s = 1; s <= full; s++) {
            int low = s & -s;                 // pin the lowest node
            int rest = s ^ low;
            for (int sub = rest; ; sub = (sub - 1) & rest) {
                int t = sub | low;       // class must hold low
                if (ind[t] && dp[s ^ t] + 1 < dp[s]) {
                    dp[s] = dp[s ^ t] + 1;
                    pick[s] = t;
                }
                if (sub == 0) break;
            }
        }

        int[] color = new int[n];
        int s = full, c = 0;
        while (s != 0) {                // peel the classes off
            c++;
            int t = pick[s];
            for (int x = t; x != 0; x &= x - 1) {
                color[Integer.numberOfTrailingZeros(x)] = c;
            }
            s ^= t;
        }
        StringBuilder sb = new StringBuilder();
        sb.append(dp[full]).append('\n');
        for (int i = 0; i < n; i++) {
            sb.append(color[i]).append(i + 1 < n ? ' ' : '\n');
        }
        System.out.print(sb);
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at n = 16 |
|---|---|---|---|
| All `kⁿ` assignments | `O(nⁿ·n)` | `O(n)` | millennia, TLE |
| All set partitions | `O(Bₙ·n)` | `O(n)` | ~100 s, TLE |
| Greedy / DSATUR | `O(n²)` | `O(n)` | instant, not minimal |
| Independent sets + submask DP | `O(3ⁿ)` | `O(2ⁿ)` | ~0.09 s, AC |

## 7. Gotchas

- **The submask loop needs its break at the bottom.** `for (sub = rest; ;
  sub = (sub - 1) & rest)` must process `sub = 0` and *then* break; testing at
  the top skips the class `{low}` alone, which is the right answer whenever
  `low` is adjacent to everything else. Moving the test also turns `(0 - 1) &
  rest` into an infinite loop.
- **`s & -s` is the lowest bit, `s & (s - 1)` is everything else.** Swapping
  them compiles fine and produces silently wrong classes.
- **Colours are 1-based** and must all lie in `1 … k`. The peel loop counts up
  from 1, so this is free — but printing 0-based masks is an easy slip.
- **`n = 1, m = 0` must still print two lines**: `1` then `1`. The output block
  runs even when there are no edges at all.
- **Any optimal colouring is accepted**, so a diff against the sample can fail
  on a correct answer. Check the property instead: `k` minimal, every colour in
  range, no edge monochromatic.
- **Memory is not a concern, speed is.** Two `int[65536]` arrays are 512 kB
  total; the `21.5` million submask steps are the whole budget, so keep the
  inner loop free of function calls and objects.

## 8. Interview angle

- **`n ≤ 16` or `n ≤ 20` is the interview's way of saying "bitmask DP".**
  Saying that out loud in the first thirty seconds is the entire opening move;
  from there the problem is bookkeeping.
- **They will ask for the cost of iterating submasks of every mask.** The
  answer is `3ⁿ`, and the reason — three choices per node — is what they are
  actually checking. Candidates who guess `4ⁿ` or `2ⁿ·2ⁿ` lose the round here.
- **Expect "what if `n = 1000`?"** There is no known exact polynomial answer;
  you fall back to DSATUR, a SAT/ILP solver, or an approximation, and you say
  so plainly. Knowing that the exponential is *unavoidable* is the senior
  signal, not a gap.
- **Transfers to** LC 1125 *Smallest Sufficient Team*, LC 1723 *Find Minimum
  Time to Finish All Jobs*, LC 698 *Partition to K Equal Sum Subsets* — all the
  same "partition a small universe, DP over masks" shape.
