# 03. Building Roads

> **CSES 1666** · [Task page](https://cses.fi/problemset/task/1666)
> **Difficulty** ★★☆☆☆ · **Pattern** Components, then bridge them
> **LeetCode cousin** Number of Operations to Make Network Connected
> (LC 1319) — identical counting, LC just skips printing the edges
> **Harness** FastIO required

---

## 1. The problem

Byteland has `n` cities and `m` existing two-way roads. Add the fewest
new roads so that every city can reach every other, and print the roads
you add.

**Input.** Two integers `n` and `m`, then `m` lines each holding `a`
and `b`: an existing road between those cities.

**Output.** First `k`, the number of new roads. Then `k` lines, each
two cities to join. Any valid solution is accepted.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `m` | `1 ≤ m ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Time limit | 1.00 s |

**Example.**

```
Input
4 2
1 2
3 4

Output
1
2 3
```

The roads split the cities into `{1,2}` and `{3,4}`. Two components
need one road between them; joining `2` and `3` does it, and so would
`1 3`, `1 4` or `2 4` — the checker accepts any of them.

---

## 2. What is really being asked

**Count the connected components, then chain them together.** If the
graph has `c` components, the answer is always `c − 1` roads, and any
set of `c − 1` roads that links the components in one chain or star
works. There is no optimisation to perform — the number is forced.

**Why `c − 1` is a floor and a ceiling.** Each new road merges at most
two components, so you cannot get from `c` to `1` in fewer than `c − 1`
moves. And picking one representative city per component and joining
representative `1` to each of the others achieves it exactly. Lower
bound meets construction, so `c − 1` is optimal — that two-line
argument is what an interviewer actually wants to hear.

**The graph is the only real work, and it is the plumbing that bites.**
`2·10⁵` undirected edges means `4·10⁵` directed entries. Building that
as `ArrayList<Integer>[]` boxes every endpoint and drops you into the
toolkit's `10⁷` ops/s tier (trap 6). Use flat `int[]` arrays.

---

## 3. Brute force

**The first idea out loud:** "for every city, BFS from it and record
which cities it reaches; group cities with identical reachable sets."
Then join one city from each group. Perfectly correct.

**Cost.** Time `O(n · (n + m))`, space `O(n + m)`.

```
n = 10⁵, m = 2·10⁵
one traversal   = n + 2m = 5 · 10⁵ steps
n traversals    = 10⁵ × 5·10⁵ = 5 × 10¹⁰
Java ≈ 10⁸ ops/s  ⇒  ~500 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** a single traversal is already half a million steps, and
running one per city multiplies that by a hundred thousand.

- `n + 2m` — each vertex popped once, each undirected edge scanned
  from both endpoints

**The fix is the observation that makes the whole problem easy:** a
traversal started at city `u` already discovers *every* city in `u`'s
component, so those cities never need their own traversal. Skipping
already-visited start vertices collapses `n` traversals into `c`, and
their total cost back down to one pass, `O(n + m)`.

---

## 4. Optimal approach

Scan cities `1 … n`. When you meet an unvisited one, it opens a new
component; record it as that component's representative and flood the
whole component from it.

```
   cities 1..6,  roads 1-2, 3-4
                                       representatives
   ┌───────┐   ┌───────┐   ┌───┐   ┌───┐
   │ 1 ─ 2 │   │ 3 ─ 4 │   │ 5 │   │ 6 │      1, 3, 5, 6
   └───────┘   └───────┘   └───┘   └───┘
       comp A      comp B    C       D        c = 4

   join rep A to every other rep:            k = c − 1 = 3
   ┌───────┐   ┌───────┐   ┌───┐   ┌───┐
   │ 1 ─ 2 │   │ 3 ─ 4 │   │ 5 │   │ 6 │
   └─┬─────┘   └─┬─────┘   └─┬─┘   └─┬─┘
     └───────────┴───────────┴───────┘
        new roads: 1 3, 1 5, 1 6
```

An isolated city is a component of size one — nothing special about it.

**The steps.**

1. Read the edges into a flat adjacency structure: `head[u]` holds the
   index of one incident edge, `nxt[e]` the next one, `to[e]` the far
   endpoint. Two entries per input road.
2. Scan `s = 1 … n`. If `vis[s]`, skip.
3. Otherwise append `s` to `reps` and run an iterative DFS from `s`
   with an `int[]` stack, marking each vertex visited **when pushed**.
4. Print `reps.length − 1`, then `reps[0] reps[i]` for `i ≥ 1`.

**Invariant.** After the scan reaches city `s`, every city `< s` is
visited, and `reps` holds exactly one city from each component seen so
far. So `reps.length` is the component count when the scan ends.

**Union-find is the equally good alternative.** `m` unions and a
component count, `O((n + m) α(n))`. Choose DFS here only because you
need a representative per component anyway and the traversal hands you
one for free; say in an interview that either is correct.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int m = io.nextInt();

        int[] head = new int[n + 1];
        Arrays.fill(head, -1);
        int[] nxt = new int[2 * m];     // flat adjacency, no boxing
        int[] to = new int[2 * m];
        int ec = 0;
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            to[ec] = b; nxt[ec] = head[a]; head[a] = ec++;
            to[ec] = a; nxt[ec] = head[b]; head[b] = ec++;
        }

        boolean[] vis = new boolean[n + 1];
        int[] stack = new int[n];       // mark-on-push ⇒ n is enough
        int[] reps = new int[n];
        int rc = 0;
        for (int s = 1; s <= n; s++) {
            if (vis[s]) continue;
            reps[rc++] = s;
            int top = 0;
            vis[s] = true;
            stack[top++] = s;
            while (top > 0) {
                int u = stack[--top];
                for (int e = head[u]; e != -1; e = nxt[e]) {
                    int v = to[e];
                    if (!vis[v]) {
                        vis[v] = true;
                        stack[top++] = v;
                    }
                }
            }
        }

        io.println(rc - 1);
        for (int i = 1; i < rc; i++) {
            io.print(reps[0]);
            io.print(" ");
            io.println(reps[i]);
        }
        io.flush();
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

        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        void print(Object o)   { sb.append(o); }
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
| BFS from every city | `O(n(n+m))` | `O(n+m)` | ~500 s — TLE |
| DSU over all edges | `O((n+m) α)` | `O(n+m)` | ~0.15 s — AC |
| One scan + iter. DFS | `O(n+m)` | `O(n+m)` | ~0.12 s — AC |

Memory: two `int[4·10⁵]` for the edge lists plus three `int[10⁵]`,
about 4 MB.

---

## 7. Gotchas

- **Recursive DFS overflows.** A path graph on `10⁵` vertices nests
  `10⁵` frames against a default stack that holds roughly `10⁴`. Use
  the explicit `int[]` stack (toolkit §4.3, Fix B), or wrap `solve` in
  a `1 << 26` stack thread. Do not submit the recursive version and
  hope the tests are shallow — CSES includes the path graph.
- **`ArrayList<Integer>[]` is the other way to TLE.** `4·10⁵` boxed
  `Integer`s in the traversal's hot loop drops you an order of
  magnitude (trap 6). Flat `head`/`nxt`/`to` arrays keep it primitive.
- **Print `0` and nothing else for an already-connected graph.** The
  loop `for i in 1 … rc−1` is empty when `rc == 1`, so this falls out
  for free — but a hand-rolled "print `reps[0] reps[1]`" special case
  will read past the array.
- **Self-loops and duplicate roads are allowed** by the constraints
  (`a` may equal `b`). They change nothing here — a self-loop finds an
  already-visited vertex — but any code that assumes `a != b`, such as
  degree bookkeeping, breaks on them.
- **`k` can be as large as `n − 1`,** which is `99 999` output lines.
  One `StringBuilder`, one flush (trap 2); `println` per line will
  TLE on its own.

---

## 8. Interview angle

- **The probe is the lower bound, not the traversal.** Anyone can flood
  fill. What separates candidates is stating "each road merges at most
  two components, so `c − 1` is necessary, and the star construction
  shows it is sufficient" before writing any code.
- **The follow-up is the weighted version:** roads now have costs and
  you want the cheapest way to connect everything. That is a minimum
  spanning forest — Kruskal with union-find — and it is exactly why
  knowing the DSU alternative to DFS pays off here.
- **A common second follow-up is online connectivity:** roads arrive
  one at a time and after each you must report the component count.
  DFS cannot answer that; DSU can, in `α(n)` per road. Naming the
  moment DSU beats traversal is the senior signal.
- **Transfers to:** LC 1319 Make Network Connected, LC 547 Number of
  Provinces, LC 323 Connected Components in an Undirected Graph.
