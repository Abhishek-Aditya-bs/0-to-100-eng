# Zero-to-Production Kubernetes Masterclass: Architecture, Networking, Helm, GitOps & AI-Era Operations

> **Target Audience:** Software, Backend, Platform, and SRE Engineers who want a single, course-replacing deep dive from first principles to running resilient, secure, cost-optimized production Kubernetes clusters (2025–2026 edition).

---

## Table of Contents

- [The Mental Model Shift: Declarative Reconciliation & Linux Containers](#the-mental-model-shift-declarative-reconciliation--linux-containers)
- [Module 1: Kubernetes Architecture & Control Plane Internals](#module-1-kubernetes-architecture--control-plane-internals)
- [Module 2: Core Workloads, Scheduling & Zero-Downtime Lifecycle](#module-2-core-workloads-scheduling--zero-downtime-lifecycle)
- [Module 3: Networking, Service Discovery, Gateway API & Service Mesh](#module-3-networking-service-discovery-gateway-api--service-mesh)
- [Module 4: Storage, Configuration & Production Secrets](#module-4-storage-configuration--production-secrets)
- [Module 5: Helm Charts, Kustomize & GitOps Mastery](#module-5-helm-charts-kustomize--gitops-mastery)
- [Module 6: Autoscaling, Karpenter & FinOps Cost Control](#module-6-autoscaling-karpenter--finops-cost-control)
- [Module 7: Security, Hardening & Supply Chain Defense](#module-7-security-hardening--supply-chain-defense)
- [Module 8: Production Observability & Day-2 Debugging Playbook](#module-8-production-observability--day-2-debugging-playbook)
- [Module 9: 2025–2026 Kubernetes Releases, AI/GPU Workloads & Ecosystem Trends](#module-9-20252026-kubernetes-releases-aigpu-workloads--ecosystem-trends)
- [Module 10: Production kubectl & helm Cheat Sheet + Staff-Level Interview Q&As](#module-10-production-kubectl--helm-cheat-sheet--staff-level-interview-qas)

---

## The Mental Model Shift: Declarative Reconciliation & Linux Containers

Most engineers struggle with Kubernetes at first because they treat it like a fancy container runner (`docker run` across multiple VMs). Kubernetes is **not** a container runtime, nor is it an imperative orchestration script. Kubernetes is a **distributed, declarative state reconciliation engine** (essentially a thermostat for infrastructure).

### 1. Imperative Scripts vs. Level-Triggered Control Loops

In traditional imperative operations (Ansible playbooks, bash scripts, SSH):
* You specify **how** to transition from state A to state B (`start 3 processes`, `reload nginx`).
* If a server reboots at 3:00 AM or a network blip drops step 4 of 7, the script is long gone—your system stays drifted until a human intervenes.

In Kubernetes, every single subsystem is a **Reconciliation Control Loop** modeled on control theory:

```text
+-------------------------------------------------------------------------+
|               THE KUBERNETES RECONCILIATION CONTROL LOOP                |
+-------------------------------------------------------------------------+
|                                                                         |
|   +------------------+       Compare        +--------------------+      |
|   |  DESIRED STATE   |--------------------->|     CONTROLLER     |      |
|   | (spec in etcd)   |                      |  (Observe -> Diff  |      |
|   | e.g., replicas:3 |                      |   -> Act -> Loop)  |      |
|   +------------------+                      +---------+----------+      |
|                                                       |                 |
|             ^                                         | Take Action     |
|             | Update status                           v (Create/Delete  |
|             |                                           Pod via API)    |
|   +---------+--------+                      +--------------------+      |
|   |  OBSERVED STATE  |<---------------------|    ACTUAL WORLD    |      |
|   | (status in etcd) |   Informer Watch     |  (Nodes, Pods, LB) |      |
|   | e.g., ready: 2   |   + Periodic Resync  +--------------------+      |
|   +------------------+                                                  |
+-------------------------------------------------------------------------+
```

**Why Level-Triggered Beats Edge-Triggered:**
* **Edge-Triggered** systems react *only* to the event ("Pod X died -> spawn Pod Y"). If the controller crashes during the event or drops a webhook, that event is lost forever and you are stuck at 2/3 replicas.
* **Level-Triggered** systems (Kubernetes) react to the **current state** ("Spec says 3, observed is 2 -> spawn 1"). Even if the controller restarts, drops 10 watch events, or hits a network partition, the very next reconciliation pass converges the cluster to the exact desired state.
* **Practical Rule for Production:** Every custom operator, Helm hook, and CI job you write must be **idempotent**—safe to run 1 time or 100 times without duplicating side effects.

### 2. Containers Under the Hood (No Magic, Just Linux Kernel Primitives)

A Linux container is **not** a lightweight VM. It is an ordinary Linux process on the host kernel wrapped in three kernel mechanisms:

1. **Linux Namespaces (What the process can *see*):**
   * `pid`: Own process tree (container thinks its app is `PID 1`, while the host sees `PID 48219`).
   * `net`: Own virtual network interface (`eth0`), IP address, routing table, and port space.
   * `mnt`: Own isolated filesystem mount table (`chroot`/`pivot_root`).
   * `uts`: Own hostname and domain name.
   * `ipc`: Isolated shared memory and message queues.
   * `user`: Maps container `UID 0` (root) to an unprivileged host UID like `65536` (GA for K8s Pods in **v1.36**!).
   * `cgroup`: Hides host cgroup hierarchy from the container.
2. **cgroups v2 (What the process can *consume*):**
   * Enforces CPU shares/quotas (`cpu.weight`, `cpu.max`), memory ceilings (`memory.max`—crossing this triggers the kernel OOM killer), PID limits (`pids.max`), and block I/O throttling.
   * Modern Linux and Kubernetes standardize on **cgroups v2** (unified hierarchy, cleaner memory pressure signaling via PSI, required for modern K8s features like Swap and Memory QoS).
3. **OverlayFS (Union Filesystem):**
   * Stacks read-only immutable **image layers** (`lowerdir`) underneath a thin writable container layer (`upperdir`), presenting a unified view (`merged`). Writes copy-on-write into `upperdir` and vanish when the container exits.

```text
+-------------------------------------------------------------------------+
|                    CONTAINER STACK ON A LINUX NODE                      |
+-------------------------------------------------------------------------+
|  kubelet ---> CRI (gRPC) ---> containerd ---> containerd-shim ---> runc |
|                                                                     |   |
|  [ Host Linux Kernel (Shared by ALL Pods on the Node) ]             v   |
|  +-------------------------------+  +-------------------------------+   |
|  | Pod A (Shared net/ipc/uts NS) |  | Pod B (Shared net/ipc/uts NS) |   |
|  | +-------------+ +-----------+ |  | +---------------------------+ |   |
|  | | App (PID 1) | | Sidecar   | |  | | App Container (PID 1)     | |   |
|  | | OverlayFS   | | OverlayFS | |  | | OverlayFS + cgroup v2     | |   |
|  | | cgroup v2   | | cgroup v2 | |  | | (cpu.max, memory.max)     | |   |
|  | +-------------+ +-----------+ |  | +---------------------------+ |   |
|  +-------------------------------+  +-------------------------------+   |
+-------------------------------------------------------------------------+
```

* **Why `containerd` (not Docker) runs in Kubernetes:** Kubernetes removed the `dockershim` bridge years ago. `kubelet` speaks the **Container Runtime Interface (CRI)** directly to `containerd` (or `CRI-O`), which invokes OCI-compliant low-level runtimes like `runc` (standard Linux containers), `gVisor`/`Kata Containers` (sandboxed VMs for untrusted workloads), or `containerd-shim-spin` (WebAssembly).

---

# Module 1: Kubernetes Architecture & Control Plane Internals

## 1.1 Full Cluster Architecture (Control Plane vs. Data Plane)

A Kubernetes cluster cleanly splits into two planes:
* **Control Plane (The Brain):** Makes global decisions, stores cluster state, schedules pods, and runs reconciliation loops. Never run user application workloads here in production.
* **Worker Nodes / Data Plane (The Muscle):** Runs your Pods, wires pod networking, mounts volumes, and reports health back to the Control Plane.

```text
+=========================================================================+
|                     CONTROL PLANE (HA: 3 or 5 Nodes)                    |
|                                                                         |
|  kubectl / Argo CD / CI                                                 |
|         | HTTPS (mTLS / OIDC)                                           |
|         v                                                               |
|  +-------------------+   gRPC (Raft)   +-----------------------------+  |
|  |  kube-apiserver   |<===============>|  etcd (3 or 5 Node Quorum)  |  |
|  | (ONLY component   |                 |  MVCC Key-Value Store       |  |
|  |  talking to etcd) |                 |  + Watch Event Streams      |  |
|  +---+-----+-----+---+                 +-----------------------------+  |
|      ^     ^     ^                                                      |
|      |     |     +------------------------+                             |
|      |     | Watch / Update               | Watch / Update              |
|  +---+-----+--------+  +------------------+--+  +--------------------+  |
|  | kube-scheduler   |  | kube-controller-mgr |  | cloud-controller-  |  |
|  | Filter/Score/Bind|  | Deploy, RS, Node,   |  | manager (LB, Node  |  |
|  +------------------+  | EndpointSlice, Job  |  | routes, Cloud API) |  |
|                        +---------------------+  +--------------------+  |
+====================================^====================================+
                                     | Watch / Heartbeat (HTTPS)
          +--------------------------+--------------------------+
          |                                                     |
+=========v=========================+ +=========================v=========+
|          WORKER NODE 1            | |          WORKER NODE 2            |
|  +-------------+  +------------+  | |  +-------------+  +------------+  |
|  |   kubelet   |  | kube-proxy |  | |  |   kubelet   |  |  Cilium    |  |
|  | (Pod agent) |  | (iptables/ |  | |  | (Pod agent) |  |  eBPF Agent|  |
|  +------+------+  |  nftables) |  | |  +------+------+  +------------+  |
|         | CRI     +------------+  | |         | CRI                     |
|  +------v------+  +-----+  +---+  | |  +------v------+  +-----+  +---+  |
|  | containerd  |  | CNI |  |CSI|  | |  | containerd  |  | CNI |  |CSI|  |
|  +------+------+  +-----+  +---+  | |  +------+------+  +-----+  +---+  |
|         v                         | |         v                         |
|  [ Pod 1 ] [ Pod 2 ] [ Pod 3 ]    | |  [ Pod 4 ] [ Pod 5 ] [ Pod 6 ]    |
+===================================+ +===================================+
```

## 1.2 Control Plane Component Deep Dive

### 1. `kube-apiserver` (The Front Door & Gatekeeper)
The API server is completely **stateless** (horizontally scalable behind a load balancer) and is the **only** component allowed to read from or write to `etcd`. Every single REST request passes through a strict pipeline:
1. **Authentication (AuthN):** Who are you? (X.509 client certs, OIDC JWTs, ServiceAccount projected tokens).
2. **Authorization (AuthZ):** Are you allowed? (RBAC, Node authorizer, Webhook).
3. **Mutating Admission:** Modify the object before saving (e.g., inject defaults, Istio sidecar/ambient labels, or in-process CEL `MutatingAdmissionPolicy`).
4. **Object Schema Validation:** Enforce OpenAPI/CRD schema types.
5. **Validating Admission:** Accept or reject (e.g., Pod Security Admission, in-process CEL `ValidatingAdmissionPolicy`, Kyverno/OPA).
6. **Persistence to `etcd`** + broadcast to Watch caches.

### 2. `etcd` (The Cluster's Single Source of Truth)
* **Raft Consensus Protocol:** Strongly consistent distributed key-value store. Quorum requires `(N / 2) + 1` healthy members:
  * 3 nodes tolerate **1 failure** (quorum = 2).
  * 5 nodes tolerate **2 failures** (quorum = 3).
  * Never run an even number (4 nodes still only tolerate 1 failure while increasing write consensus overhead!).
* **MVCC & `resourceVersion`:** Every mutation increments a global monotonic revision number (`resourceVersion`). Optimistic concurrency control rejects stale writes with `409 Conflict` instead of silently clobbering state.
* **Storage & Latency Sensitivity:** `etcd` writes to a Write-Ahead Log (WAL) on disk before confirming quorum. Slow disks (`etcd_disk_wal_fsync_duration_seconds > 25ms`) cause Raft leader elections and cluster-wide control plane freezes. Always run `etcd` on dedicated low-latency NVMe SSDs and keep database size well under the 8 GB hard ceiling (compact + defrag regularly).

### 3. `kube-scheduler` (The Placement Engine)
Watches for Pods with `spec.nodeName == ""` and runs a pluggable **Scheduling Framework** pipeline:
1. **Scheduling Queue:** Orders pending pods by `PriorityClass`.
2. **Filter (Predicates):** Eliminates nodes that cannot run the pod (insufficient CPU/RAM, NodeSelector/Affinity mismatch, Taints without Tolerations, PVC zone mismatch, port conflicts).
3. **Score (Priorities):** Ranks surviving nodes from 0–100 (least allocated vs. bin-packing, topology spread balance, image locality, affinity weights).
4. **Reserve & Permit:** Optimistically reserves resources in scheduler cache (and handles gang/co-scheduling gates).
5. **Bind:** Writes `spec.nodeName = "worker-2"` back to `kube-apiserver`. *(Notice: `kube-scheduler` never touches a node directly!)*

### 4. `kube-controller-manager` & Informer Architecture
Bundles dozens of core controllers (Deployment, ReplicaSet, StatefulSet, Job, Node Lifecycle, EndpointSlice, ServiceAccount, Garbage Collector) into a single binary with **Leader Election** (active-standby HA; **Coordinated Leader Election** entered Beta in K8s 1.33 to enforce deterministic version-skew-safe leader selection during rolling upgrades).

**How Controllers Avoid DDoSing the API Server:**
Controllers do *not* poll `kube-apiserver` every second. They use `client-go` **SharedInformers**:
1. Perform one initial `LIST` to populate a local in-memory cache (indexed by namespace/name).
2. Open a single long-lived HTTP/2 `WATCH` stream starting from the returned `resourceVersion` (served by the API server's in-memory Watch Cache, not hitting `etcd` directly).
3. On change events, enqueue only the object key (`ns/name`) into a rate-limited deduplicating **Workqueue**, and worker goroutines reconcile against desired state.

### 5. Worker Node Agents & Pluggable Interfaces (CRI / CNI / CSI)
* **`kubelet`:** Runs as a systemd daemon on every worker node. Watches `kube-apiserver` for Pods bound to its `nodeName`, invokes CRI/CNI/CSI to start containers, executes probes, reports `PodStatus` and `NodeStatus` heartbeats (via lightweight `Lease` objects every 10s).
* **CRI (Container Runtime Interface):** Decouples `kubelet` from container runtimes (`containerd`, `CRI-O`).
* **CNI (Container Network Interface):** Wires pod virtual ethernet pairs (`veth`), assigns Pod IPs, and programs routing/policies (`Cilium`, `Calico`, `AWS VPC CNI`, `Flannel`).
* **CSI (Container Storage Interface):** Out-of-tree plugins for cloud/on-prem block & file storage (`aws-ebs-csi`, `ceph-csi`, `nfs-csi`).

## 1.3 Life of a `kubectl apply` (End-to-End Sequence)

Trace what actually happens when you run `kubectl apply -f deployment.yaml` (asking for `replicas: 3`):

```text
kubectl    apiserver      etcd      deploy-ctrl  rs-ctrl   sched    kubelet
  |            |            |            |          |        |         |
  | 1. PATCH   |            |            |          |        |         |
  | (SSA)----->| AuthN/Z +  |            |          |        |         |
  |            | Admission  |            |          |        |         |
  |            | 2. Write-->| (Raft)     |          |        |         |
  |            |<--OK-------+            |          |        |         |
  |<--200 OK---+            |            |          |        |         |
  |            | 3. Watch Event (Deploy) |          |        |         |
  |            +------------------------>|          |        |         |
  |            | 4. Create ReplicaSet    |          |        |         |
  |            |<------------------------+          |        |         |
  |            | 5. Watch Event (RS)                |        |         |
  |            +----------------------------------->|        |         |
  |            | 6. Create 3 Pods (nodeName: "")    |        |         |
  |            |<-----------------------------------+        |         |
  |            | 7. Watch Event (Unbound Pods)               |         |
  |            +-------------------------------------------->| Filter/ |
  |            | 8. Bind Pod -> worker-node-1                | Score   |
  |            |<--------------------------------------------+         |
  |            | 9. Watch Event (Pod bound to worker-node-1)           |
  |            +------------------------------------------------------>|
  |            |                                  10. CRI: pull & run  |
  |            |                                      CNI: assign IP   |
  |            |                                      CSI: mount vol   |
  |            | 11. Update Pod status: Running, Ready=True            |
  |            |<------------------------------------------------------+
```

**Staff-Engineer Insight:** Notice how **zero** components call each other directly! `DeploymentController` doesn't call `ReplicaSetController`; `kube-scheduler` doesn't call `kubelet`. Everything communicates asynchronously via `kube-apiserver` state mutations and Watch streams (the **Blackboard Architecture**). This decouples failure domains so any single control-plane component can restart without breaking running workloads.

---

# Module 2: Core Workloads, Scheduling & Zero-Downtime Lifecycle

## 2.1 Pods, Init Containers & Native Sidecar Containers (GA in K8s 1.33)

A **Pod** is the smallest schedulable unit in Kubernetes—a logical host containing one or more tightly coupled containers that share:
* The same **Network Namespace** (same IP, communicate via `localhost`, must not collide on ports)—held open by an invisible lightweight **`pause` container** (`registry.k8s.io/pause`).
* The same **IPC Namespace** and optional **Storage Volumes** (`emptyDir`, PVCs).

**Container Execution Types Inside a Pod:**
1. **Standard `initContainers`:** Run sequentially to completion *before* app containers start (e.g., waiting for a DB, fetching config, running schema checks). If one fails, the Pod restarts.
2. **Native Sidecar Containers (GA in Kubernetes 1.33):** Defined under `initContainers` with **`restartPolicy: Always`**.
   * **Why this was a massive fix:** Previously, sidecars (Envoy proxies, Vault agents, Fluent Bit log shippers) ran in `spec.containers` alongside the app. That caused two notorious bugs: (a) apps started before the Envoy proxy was ready and failed requests, and (b) `Job` pods never completed because the sidecar kept running forever after the batch container exited!
   * **How Native Sidecars solve it:** They start *first* (blocking app startup until their `startupProbe`/`readinessProbe` passes), stay alive for the entire Pod lifetime, **do not** block `Job` completion, and automatically terminate **after** all main app containers have cleanly exited.

## 2.2 Workload Controllers Compared

| Controller | Identity & Storage | Ordering | Primary Use Cases |
| :--- | :--- | :--- | :--- |
| **Deployment** (manages ReplicaSets) | Ephemeral random Pod names (`api-7d8f9-x2k9p`); shared or stateless storage | Parallel creation/deletion | Stateless APIs, web frontends, microservices, workers |
| **StatefulSet** (+ Headless Service) | Stable ordinal hostnames (`pg-0`, `pg-1`) + sticky per-Pod PVCs (`volumeClaimTemplates`) | Sequential (`0 -> 1 -> 2`; reverse on delete) or `Parallel` | Databases (Postgres/Cassandra), Kafka, etcd, ZooKeeper, Redis Cluster |
| **DaemonSet** | 1 Pod per matching Node (or all nodes via tolerations) | Node-bound | Log collectors (Fluent Bit), metrics (`node-exporter`), CNI (`cilium`), CSI node drivers |
| **Job** | Runs to completion (`completions`, `parallelism`, `Indexed` mode) | Batch / Retry (`backoffLimit`) | DB migrations, ETL tasks, ML training runs |
| **CronJob** | Spawns Jobs on cron schedule (`concurrencyPolicy: Forbid`) | Scheduled | Nightly reports, DB backups, certificate rotations |

* **StatefulSet Headless Service (`clusterIP: None`):** Instead of returning one virtual VIP, CoreDNS returns individual `A`/`AAAA` records for every ordinal Pod: `pg-0.pg-headless.prod.svc.cluster.local`, allowing Raft/Paxos peers to discover each other directly. *(Also note: **Auto-remove PVCs on StatefulSet delete/scale-down** via `persistentVolumeClaimRetentionPolicy` graduated to GA in **K8s 1.32**!)*

## 2.3 Deployment Strategies: RollingUpdate, Blue-Green & Canary

* **RollingUpdate (Default):** Tuned by `maxSurge` (extra pods allowed during rollout) and `maxUnavailable` (pods allowed down). For strict zero-downtime capacity, set `maxUnavailable: 0` and `maxSurge: 25%`.
* **Blue-Green:** Run v2 (Green) at 100% capacity alongside v1 (Blue), smoke-test Green via preview route, then atomically flip Service selector or Gateway `HTTPRoute` weight from 100/0 to 0/100. Instant rollback, 2x peak compute cost during deploy.
* **Canary:** Route 5% -> 25% -> 50% -> 100% of live traffic to v2 while monitoring error rate and p99 latency. Native `Deployment` cannot do percentage traffic routing accurately (only coarse replica ratios); use **Gateway API `HTTPRoute` weights** + **Argo Rollouts** for automated metric-gated canaries.

## 2.4 Probes & The Zero-Downtime Shutdown Race Condition

### The Three Probes (Know the Failure Traps!)
1. **`startupProbe`:** Protects slow-starting apps (e.g., JVM/Spring Boot taking 45s). Disables liveness and readiness probes until startup succeeds.
2. **`readinessProbe`:** Controls whether the Pod's IP is added to the Service's `EndpointSlice`. Failing readiness **removes the pod from load balancing** without killing it. Check local readiness, *not* flaky downstream third-party APIs (otherwise one slow partner takes down your entire fleet!).
3. **`livenessProbe`:** Controls whether `kubelet` kills and restarts the container. **The #1 Production Anti-Pattern:** Pointing `livenessProbe` at a database health check! If the DB blips for 10 seconds, Kubernetes will restart every single API pod simultaneously, creating a thundering-herd outage when the DB recovers. Only check for unrecoverable *local* deadlocks.

### Zero-Downtime Graceful Shutdown Timeline

When a Pod is deleted (scale-down, rolling deploy, node drain), **two things happen in parallel asynchronously**:
1. `kubelet` sends `SIGTERM` to the container (after running `preStop`).
2. `EndpointSliceController` removes the Pod IP -> `kube-proxy` / Cilium / Envoy Ingress updates routing rules across all nodes.

**The Race Condition:** `kubelet` often sends `SIGTERM` *before* every node's `kube-proxy`/load balancer finishes removing the Pod IP! If your app shuts down immediately on `SIGTERM`, in-flight traffic arriving 1–3 seconds later hits `Connection Refused (502/503)`.

**The Fix:** Add a `preStop` sleep (native `sleep` action graduated to **GA in K8s 1.32**—no shell/binary needed in distroless images!) + graceful server drain + `terminationGracePeriodSeconds` > `preStop` + max in-flight request duration:

```text
Time (s)  CONTROL PLANE / NETWORK               WORKER NODE / POD
  0s      Pod marked "Terminating"              kubelet starts preStop hook:
          |                                       sleep: 10s
          +-> EndpointSlice removes Pod IP      (App STILL serving 200 OK
          +-> kube-proxy/Cilium/LB syncs         for lingering packets!)
  2-5s    All nodes & LB stop sending           [Safe absorption window]
          NEW traffic to this Pod IP
 10s      No new requests arriving              preStop completes ->
                                                kubelet sends SIGTERM to PID 1
 10-25s                                         App closes listening socket,
                                                drains in-flight DB/HTTP txns
 25s                                            App exits cleanly (Code 0)
 (60s)                                          (Hard deadline: SIGKILL if
                                                 still alive at grace limit!)
```

## 2.5 Resource Management, QoS Classes & The CPU Throttling Trap

| QoS Class | How It's Assigned | Eviction Priority (Under Node Memory Pressure) |
| :--- | :--- | :--- |
| **Guaranteed** | Every container sets `requests == limits` for **both** CPU and Memory | **Last** to be evicted (highest protection; eligible for Static CPU Manager pinning) |
| **Burstable** | At least one container sets a CPU or Memory request/limit (not matching Guaranteed) | Evicted **second** (ordered by highest memory usage above request) |
| **BestEffort** | Zero requests and zero limits on all containers | Evicted **first** (never use in production!) |

### Two Crucial Production Physics Laws:
1. **Memory is Incompressible (`OOMKilled` / Exit Code 137):** If a container exceeds `limits.memory`, the Linux kernel immediately kills it with `SIGKILL` (`Exit 137`). **Production Best Practice:** Set `requests.memory == limits.memory` for predictable scheduling and zero surprise node-level OOM evictions.
2. **CPU is Compressible (The CFS Throttling Trap):** Kubernetes enforces `limits.cpu` via Linux CFS (`cpu.max`) using a **100ms quota period**. A container with `limits.cpu: 1` gets 100ms of CPU time every 100ms. If a multi-threaded Go/Java app uses 4 cores for 25ms during a GC pause or JSON burst, it burns its entire 100ms budget in 25ms—and is **frozen for the remaining 75ms**, causing brutal p99 latency spikes even when the node has 50% idle CPU!
   * **Modern Production Pattern:** Always set accurate `requests.cpu` (for scheduling and proportional `cpu.weight` contention sharing), and **omit `limits.cpu`** on latency-sensitive workloads (unless hard multi-tenant isolation or Guaranteed QoS CPU pinning is required).

## 2.6 Scheduling Controls & Production Deployment YAML

* **PodDisruptionBudget (PDB):** Protects availability during *voluntary* disruptions (node drains, cluster upgrades, Karpenter consolidation) via `minAvailable` or `maxUnavailable`. *(Warning: Setting `minAvailable: 100%` or `maxUnavailable: 0` will permanently block node drains and break cluster upgrades!)*
* **Taints & Tolerations:** Repel pods from specialized nodes (e.g., GPU nodes tainted `nvidia.com/gpu=true:NoSchedule`; only GPU pods with matching toleration can land there). Effects: `NoSchedule`, `PreferNoSchedule`, `NoExecute` (evicts existing pods).
* **Node Affinity & Pod Anti-Affinity:** Attract pods to specific node pools (`requiredDuringSchedulingIgnoredDuringExecution` vs `preferred...`) or repel replicas of the same app from sharing a host.
* **Topology Spread Constraints:** Evenly distribute replicas across Availability Zones (`topology.kubernetes.io/zone`) and hosts (`kubernetes.io/hostname`) using `maxSkew: 1`.

```yaml
apiVersion: apps/v1
kind: Deployment
metadata:
  name: payments-api
  namespace: prod-payments
spec:
  replicas: 6
  strategy:
    type: RollingUpdate
    rollingUpdate:
      maxUnavailable: 0
      maxSurge: 25%
  selector:
    matchLabels:
      app: payments-api
  template:
    metadata:
      labels:
        app: payments-api
    spec:
      terminationGracePeriodSeconds: 60
      topologySpreadConstraints:
        - maxSkew: 1
          topologyKey: topology.kubernetes.io/zone
          whenUnsatisfiable: DoNotSchedule
          labelSelector:
            matchLabels:
              app: payments-api
      initContainers:
        # Native Sidecar Container (GA in K8s 1.33+): starts first, exits last
        - name: log-shipper
          image: ghcr.io/fluent/fluent-bit:3.2
          restartPolicy: Always
          resources:
            requests: { cpu: "50m", memory: "64Mi" }
            limits:   { memory: "64Mi" }
      containers:
        - name: api
          image: ghcr.io/org/payments-api:v2.14.0
          ports:
            - containerPort: 8080
          resources:
            requests: { cpu: "500m", memory: "1Gi" }
            limits:   { memory: "1Gi" } # No CPU limit -> avoids CFS throttling
          startupProbe:
            httpGet: { path: /healthz/startup, port: 8080 }
            failureThreshold: 30
            periodSeconds: 2
          readinessProbe:
            httpGet: { path: /healthz/ready, port: 8080 }
            periodSeconds: 5
          livenessProbe:
            httpGet: { path: /healthz/live, port: 8080 }
            periodSeconds: 15
          lifecycle:
            preStop:
              sleep: { seconds: 10 } # GA in K8s 1.32 (works on distroless!)
---
apiVersion: policy/v1
kind: PodDisruptionBudget
metadata:
  name: payments-api-pdb
  namespace: prod-payments
spec:
  minAvailable: "80%"
  selector:
    matchLabels:
      app: payments-api
```

---

# Module 3: Networking, Service Discovery, Gateway API & Service Mesh

## 3.1 The Kubernetes Flat Network Model & CNI

Kubernetes enforces three strict networking invariants implemented by your **CNI plugin**:
1. Every Pod gets its own unique routable IP address.
2. Any Pod can talk to any other Pod on any node **without NAT** (Pod A sees Pod B's real IP).
3. Agents on a node (`kubelet`) can talk to all Pods on that node.

**Two CNI Data-Plane Models:**
* **Overlay Networks (VXLAN / Geneve — Flannel, Calico VXLAN, Cilium Tunnel):** Encapsulates pod packets inside UDP packets between nodes. Works anywhere (on-prem, bare metal, any cloud) with zero VPC IP exhaustion; adds slight encapsulation MTU overhead.
* **Native / Underlay Routing (AWS VPC CNI, Cilium ENI/Native-Routing, Calico BGP):** Assigns real VPC/routable IPs directly to pods or advertises pod CIDRs via BGP. Zero encapsulation overhead and line-rate throughput, but requires careful VPC CIDR planning (use AWS VPC CNI prefix delegation `/28` to avoid ENI IP exhaustion).

## 3.2 Services, EndpointSlices & CoreDNS

Because Pod IPs are ephemeral, a **Service** provides a stable Virtual IP (VIP) and DNS name:
* **`ClusterIP` (Default):** Internal-only VIP routable inside the cluster.
* **`NodePort`:** Opens a static port (`30000–32767`) on *every* node and forwards to the ClusterIP.
* **`LoadBalancer`:** Provisions a cloud L4/L7 LB (AWS NLB/ALB, GCP GLB) targeting NodePorts or directly targeting Pod IPs (`externalTrafficPolicy: Local` preserves real client source IP and avoids an extra cross-node hop!).
* **`Headless` (`clusterIP: None`):** No VIP; CoreDNS resolves directly to all ready Pod IPs.
* **`EndpointSlices`:** Replaced legacy `Endpoints` objects. Instead of rewriting one giant 5,000-IP object every time a single Pod restarts (causing massive control-plane network amplification), `EndpointSlices` shard endpoints into chunks of max **100 IPs**, delivering O(1) incremental updates.

### CoreDNS & The Hidden `ndots:5` Latency Trap
Every Pod's `/etc/resolv.conf` defaults to:
```text
nameserver 10.96.0.10
search prod-payments.svc.cluster.local svc.cluster.local cluster.local
options ndots:5
```
If your app queries an external domain like `api.stripe.com` (only **2 dots**, which is `< 5`), Linux tries **4 DNS lookups sequentially** (`api.stripe.com.prod-payments.svc.cluster.local` -> `...svc.cluster.local` -> `...cluster.local` -> finally `api.stripe.com.`), multiplying CoreDNS QPS by 4–5x (8–10x with IPv4+IPv6)!
* **Fixes:** Use `NodeLocal DNSCache` (per-node caching DaemonSet), append a trailing dot (`api.stripe.com.`) for hot external hosts, or set `dnsConfig: { options: [{ name: ndots, value: "2" }] }` on high-QPS pods.

## 3.3 `kube-proxy` (`iptables` / `IPVS` / `nftables`) vs. Cilium eBPF

Traditionally, `kube-proxy` watched Services/EndpointSlices and programmed kernel packet rules:
* **`iptables` (Legacy Default):** Sequential linear rule list (`O(N)`). At 5,000+ Services, every packet traverses thousands of rules and every endpoint change rewrites the entire table.
* **`IPVS`:** Linux kernel hash table (`O(1)` lookup), supports least-connection algorithms, but still relies on iptables for SNAT/masquerading.
* **`nftables` (Modern kube-proxy backend, maturing through K8s 1.33–1.37):** Replaces legacy `iptables` inside `kube-proxy` with atomic, indexed rule sets and vastly lower CPU overhead.
* **Cilium eBPF (`kube-proxy` Replacement — Industry Gold Standard):** Compiles C programs verified by the Linux kernel and attaches them directly to socket (`sockops`/`cgroup`) and NIC (`XDP`/`TC`) hooks. Translates ClusterIP -> Pod IP at the `connect()` syscall with **zero** `iptables` traversal!

```text
LEGACY kube-proxy (iptables O(N) Packet Path):
+-------+  sock   +----------+  netfilter   +--------------+  route  +----+
| Pod A |-------->| TCP/IP   |------------->| iptables     |-------->|eth0|
|       |         | Stack    | (Walks 1000s | PREROUTING + |         |    |
+-------+         +----------+  of rules!)  | KUBE-SVC/DNAT|         +----+
                                            +--------------+

MODERN CILIUM eBPF (kube-proxy-less O(1) Socket-Level Path):
+-------+  connect() +---------------------+   Direct Pod IP   +----------+
| Pod A |----------->| eBPF cgroup/connect |------------------>| TCP/IP   |
|       |            | O(1) BPF Hash Map   | (Zero iptables,   | -> eth0  |
+-------+            | VIP -> Backend Pod  |  skips conntrack) +----------+
                     +---------------------+
```

## 3.4 NetworkPolicies (Zero-Trust Micro-Segmentation)

By default, Kubernetes networking is **allow-all** (any compromised pod in `dev` can hit your database in `prod`). `NetworkPolicy` enforces L3/L4 firewall rules (requires a CNI that enforces them like Cilium or Calico—Flannel ignores them!).

**Golden Production Pattern:** Apply a **Default-Deny All Ingress & Egress** policy in every namespace, then explicitly whitelist DNS (UDP/TCP 53 to `kube-dns`) and required service-to-service paths. For L7 policies (e.g., allow `GET /v1/orders` or FQDN egress to `*.stripe.com`), use **CiliumNetworkPolicy**.

```yaml
apiVersion: networking.k8s.io/v1
kind: NetworkPolicy
metadata:
  name: default-deny-all
  namespace: prod-payments
spec:
  podSelector: {} # Applies to ALL pods in namespace
  policyTypes: ["Ingress", "Egress"]
```

## 3.5 Ingress NGINX Retirement & The Shift to Gateway API (2025–2026)

> **CRITICAL 2026 UPDATE:** In November 2025, Kubernetes SIG Network announced the retirement of the community **`kubernetes/ingress-nginx`** controller; it reached **End-of-Life (EOL) in March 2026** (archived, no more CVE patches). Note: the core Kubernetes `Ingress` v1 API is feature-frozen (not deleted) and commercial F5 NGINX Ingress has a separate lifecycle—but any cluster still running community `ingress-nginx` must migrate immediately to **Gateway API**.

**Why Gateway API (v1.2–v1.5) Replaced `Ingress`:**
`Ingress` crammed infrastructure, TLS, and app routing into one monolithic object, forcing vendors to invent hundreds of fragile, unportable annotations (`nginx.ingress.kubernetes.io/configuration-snippet`—a major CVE vector).

**Gateway API** introduces a clean, **role-oriented**, expressive CRD hierarchy:
1. **`GatewayClass`** (Infrastructure Provider): Defines the controller implementation (`envoy-gateway`, `istio`, `cilium`, `nginx-gateway-fabric`, `kgateway`).
2. **`Gateway`** (Platform / Cluster Ops): Provisions the actual LoadBalancer, listeners (ports 80/443), TLS certs, and allowed route namespaces.
3. **`HTTPRoute` / `GRPCRoute` / `TLSRoute`** (App Developers): Native header matching, URL rewrites, timeouts/retries (Standard in v1.2), fractional traffic mirroring (Standard in v1.3), `BackendTLSPolicy` mTLS (v1.4), and **weighted canary traffic splitting**—zero custom annotations!
4. **`ReferenceGrant`**: Explicit opt-in permission for cross-namespace routing (eliminates cross-tenant Secret/Service hijacking).

```yaml
apiVersion: gateway.networking.k8s.io/v1
kind: Gateway
metadata:
  name: prod-edge-gw
  namespace: infra-gateway
spec:
  gatewayClassName: envoy-gateway
  listeners:
    - name: https
      protocol: HTTPS
      port: 443
      hostname: "api.example.com"
      tls:
        mode: Terminate
        certificateRefs:
          - name: api-example-tls
      allowedRoutes:
        namespaces:
          from: Selector
          selector:
            matchLabels: { gateway-access: "prod" }
---
apiVersion: gateway.networking.k8s.io/v1
kind: HTTPRoute
metadata:
  name: payments-canary-route
  namespace: prod-payments
spec:
  parentRefs:
    - name: prod-edge-gw
      namespace: infra-gateway
  hostnames: ["api.example.com"]
  rules:
    - matches:
        - path: { type: PathPrefix, value: /v1/payments }
      timeouts:
        request: 10s
      backendRefs:
        - name: payments-api-stable
          port: 8080
          weight: 90
        - name: payments-api-canary
          port: 8080
          weight: 10
```

## 3.6 Service Mesh: Traditional Sidecar vs. Istio Ambient Mesh (GA)

A Service Mesh provides automatic **mTLS (SPIFFE identity)**, L7 traffic management, retries/circuit breaking, and golden-signal telemetry without changing app code.

For years, meshes injected an **Envoy sidecar container into every single Pod**. At 5,000 pods, that meant 5,000 Envoy processes eating hundreds of GB of RAM, complex upgrades (every app pod had to restart to patch an Envoy CVE!), and double TCP/IP stack traversal.

**The 2025–2026 Paradigm Shift — Sidecarless Meshes:**
* **Istio Ambient Mesh (GA):** Splits the data plane into two layers:
  1. **`ztunnel` (L4 Node DaemonSet):** Ultra-lightweight Rust proxy running *once per node*. Transparently intercepts pod traffic via HBONE (HTTP/2 CONNECT mTLS tunnels) for zero-trust encryption and L4 authorization—cutting mesh CPU/RAM overhead by **up to 90%**.
  2. **`Waypoint` Proxy (Optional L7 Envoy):** Deployed per-namespace/service *only* when you actually need L7 features (header routing, HTTP retries, L7 RBAC, Gateway API routes).
* **Cilium Service Mesh:** Pushes L4 mTLS (WireGuard/IPsec + SPIFFE) into the Linux kernel via eBPF and uses per-node Envoy only for L7 policies.

```text
TRADITIONAL SIDECAR MESH                ISTIO AMBIENT MESH (GA, SIDECARLESS)
+---------------------------------+     +----------------------------------+
| Node 1                          |     | Node 1                           |
| +-------------+ +-------------+ |     | +-------------+  +-------------+ |
| | Pod A       | | Pod B       | |     | | Pod A       |  | Pod B       | |
| | [App][Envoy]| | [App][Envoy]| |     | | [App Only]  |  | [App Only]  | |
| +------+------+ +------+------+ |     | +------+------+  +------+------+ |
|        |  mTLS (L4+L7) |        |     |        |                |        |
|        +---------------+        |     | +------v----------------v------+ |
| * 1 Envoy per Pod (High RAM)    |     | | ztunnel (Rust L4 DaemonSet)  | |
| * Restart apps to upgrade Envoy |     | +--------------+---------------+ |
+---------------------------------+     |                | (Opt-in L7)     |
                                        |        [ Waypoint Proxy ]        |
                                        +----------------------------------+
```

---

# Module 4: Storage, Configuration & Production Secrets

## 4.1 Volumes, PV/PVC & CSI Dynamic Provisioning

Containers have ephemeral filesystems. Kubernetes abstracts durable storage into three decoupled resources:
* **`StorageClass` (Cluster Admin):** Defines the CSI driver (`ebs.csi.aws.com`, `pd.csi.storage.gke.io`, `rbd.csi.ceph.com`), disk tier (`gp3` IOPS/throughput), `reclaimPolicy` (`Delete` vs `Retain`—always use `Retain` for production databases!), `allowVolumeExpansion: true`, and **`volumeBindingMode: WaitForFirstConsumer`**.
  * *Why `WaitForFirstConsumer` is mandatory:* With `Immediate` binding, AWS might create an EBS volume in `us-east-1a`, while the scheduler wants to place the Pod in `us-east-1b` (because of affinity/capacity)—leaving the Pod stuck `Pending` forever! `WaitForFirstConsumer` delays disk creation until the scheduler picks the node and AZ.
* **`PersistentVolumeClaim` (PVC — Developer):** A request for storage (`100Gi`, `ReadWriteOnce`, `storageClassName: gp3-retain`).
* **`PersistentVolume` (PV — Provisioned Resource):** The actual cluster-scoped backing disk bound 1:1 to the PVC.

```text
+-------------------------------------------------------------------------+
|               CSI DYNAMIC PROVISIONING LIFECYCLE                        |
+-------------------------------------------------------------------------+
|  1. Dev creates PVC (gp3-retain, WaitForFirstConsumer) + Pod            |
|                                |                                        |
|                                v                                        |
|  2. kube-scheduler picks Worker Node in AZ-1a -> binds Pod              |
|                                |                                        |
|                                v                                        |
|  3. CSI Controller (external-provisioner) calls Cloud API:              |
|     CreateVolume(100Gi, gp3, AZ-1a) -> creates PV & binds to PVC        |
|                                |                                        |
|                                v                                        |
|  4. CSI external-attacher attaches EBS/PD block device to Worker Node   |
|                                |                                        |
|                                v                                        |
|  5. kubelet -> CSI Node Plugin (DaemonSet):                             |
|     NodeStageVolume (format ext4/xfs) -> NodePublishVolume (bind mount) |
|                                |                                        |
|                                v                                        |
|  6. Container starts with durable disk mounted at /var/lib/postgresql   |
+-------------------------------------------------------------------------+
```

**Access Modes & Snapshots:**
* **`ReadWriteOnce` (`RWO`):** Read-write by a single **Node** (block storage: EBS, GCP PD, Ceph RBD).
* **`ReadWriteOncePod` (`RWOP`):** Strict single **Pod** access across the whole cluster.
* **`ReadWriteMany` (`RWX`):** Concurrent read-write across many nodes (shared filesystems: AWS EFS, GCP Filestore, CephFS, NFS).
* **Snapshots:** `VolumeSnapshot` (single PVC backup) and **Volume Group Snapshot** (**GA in K8s 1.36**—takes crash-consistent simultaneous snapshots across multiple volumes, e.g., Postgres data + WAL disks!).
* **OCI Image Volume Source (Beta/Alpha maturation in K8s 1.35–1.36):** Mounts immutable OCI artifacts (like 20 GB LLM model weights or static config bundles) directly as read-only Pod volumes without baking them into app images!

## 4.2 ConfigMaps, Secrets & Production Secret Management

### ConfigMaps & The `subPath` Trap
* Mount ConfigMaps as **environment variables** (`envFrom`) for startup flags (requires Pod restart to pick up changes) OR as **volume files** (kubelet automatically updates the symlinked files within ~60s!).
* **The `subPath` Trap:** If you mount a single file via `volumeMounts[].subPath: app.yaml`, Kubernetes **disables automatic updates**—editing the ConfigMap will never update the file inside the running container. Mount the directory instead, or trigger rolling updates via checksum annotations.

### Secrets: Base64 Is Encoding, NOT Encryption
By default, Kubernetes `Secret` objects are stored as **plaintext base64 inside `etcd`**. Anyone with `etcd` disk snapshot access or overly broad `get secrets` RBAC can read every production credential.

**Mandatory Production Hardening Layers:**
1. **Encrypt `etcd` at Rest (KMS v2):** Configure `EncryptionConfiguration` on `kube-apiserver` using **KMS v2** (AWS KMS, GCP KMS, Azure Key Vault, Vault Transit) for envelope encryption (DEK rotated per key, wrapped by cloud KEK).
2. **Never Commit Plaintext Secrets to Git:** Choose one of two GitOps-safe patterns:
   * **External Secrets Operator (ESO — Modern Production Standard):** Secrets live in AWS Secrets Manager / GCP Secret Manager / HashiCorp Vault. You commit a safe `ExternalSecret` YAML to Git; ESO fetches the live values via Workload Identity, creates/syncs native K8s `Secret`s, and auto-rotates them.
   * **Secrets Store CSI Driver:** Mounts secrets directly from Vault / AWS / Azure into the Pod's in-memory `tmpfs` volume—secrets **never touch `etcd` at all!**
   * *(Legacy/small-cluster alternative: **SOPS** with KMS/age or **Bitnami Sealed Secrets** to commit asymmetrically encrypted secrets to Git.)*

```yaml
apiVersion: external-secrets.io/v1beta1
kind: ExternalSecret
metadata:
  name: payments-db-creds
  namespace: prod-payments
spec:
  refreshInterval: 1h
  secretStoreRef:
    name: aws-secretsmanager-store
    kind: ClusterSecretStore
  target:
    name: payments-db-secret # Native K8s Secret auto-created & rotated by ESO
  data:
    - secretKey: DATABASE_URL
      remoteRef:
        key: prod/payments/db
        property: url
```

---

# Module 5: Helm Charts, Kustomize & GitOps Mastery

## 5.1 Helm Architecture & The Helm v4 Leap (Nov 2025)

**Helm** is the package manager for Kubernetes. It bundles related Kubernetes manifests (`Deployment`, `Service`, `HTTPRoute`, `PDB`, `HPA`, `ServiceAccount`) into a versioned, parameterized unit called a **Chart**, renders them via Go templates against environment-specific `values.yaml`, and tracks each installed **Release** inside the cluster (stored as compressed `Secret` objects in the release namespace).

```text
+-------------------------------------------------------------------------+
|                    HELM v4 RENDER & APPLY PIPELINE                      |
+-------------------------------------------------------------------------+
|  OCI Registry (oci://ghcr.io/org/charts/payments:1.4.0)                 |
|         |                                                               |
|         v  (Content-Addressable Local Cache)                            |
|  +---------------+   +-------------------+                              |
|  | Chart Package | + | values-prod.yaml  |                              |
|  | (templates/)  |   | (--set overrides) |                              |
|  +-------+-------+   +---------+---------+                              |
|          |                     |                                        |
|          +----------+----------+                                        |
|                     v                                                   |
|          +---------------------+   Optional: Wasm Plugin Post-Renderer  |
|          | Go Template Engine  |-----------------------------------+    |
|          | (Sprig + _helpers)  |                                   |    |
|          +----------+----------+                                   |    |
|                     v                                              v    |
|          [ Rendered K8s Manifests ] <------------------------------+    |
|                     |                                                   |
|                     | Helm v4: Server-Side Apply (SSA managedFields)    |
|                     |          + kstatus Health Waiting                 |
|                     v                                                   |
|          +---------------------+      Stores Release History Secret:    |
|          |   kube-apiserver    |----> sh.helm.release.v1.payments.v7    |
|          +---------------------+                                        |
+-------------------------------------------------------------------------+
```

**What Changed in Helm v4 (Released Nov 2025; Helm v3 EOL Feb 2027):**
1. **Native Server-Side Apply (SSA):** Replaces Helm v3's fragile client-side 3-way strategic merge patch! API server tracks field ownership (`managedFields`), ending the notorious tug-of-war where Helm overwrote live HPA replica counts or Argo CD mutations.
2. **`kstatus`-Based Waiting:** `helm upgrade --wait` now evaluates real resource convergence (including custom resources and StatefulSets) instead of naive ready checks.
3. **WebAssembly (Wasm) Plugins:** Sandboxed, cross-platform Wasm plugins alongside legacy shell plugins. *(Breaking change: `--post-renderer` must now be a formal Helm plugin, not an arbitrary binary path.)*
4. **OCI Registries First-Class:** Push/pull charts as standard OCI artifacts alongside container images (`helm push mychart-1.0.0.tgz oci://ghcr.io/org/charts`), signed with Cosign—no more separate ChartMuseum servers!

## 5.2 Chart Anatomy & Production Go Templating Idioms

```text
payments-chart/
├── Chart.yaml            # Name, chart version, appVersion, dependencies
├── Chart.lock            # Exact pinned subchart versions (commit to Git!)
├── values.yaml           # Safe, documented default configuration
├── values.schema.json    # JSON Schema validation (catches typos pre-apply!)
├── charts/               # Vendored dependency subcharts (.tgz)
├── .helmignore           # Files excluded during packaging
└── templates/
    ├── _helpers.tpl      # Reusable named templates (labels, fullname)
    ├── deployment.yaml   # Core workload manifest
    ├── service.yaml
    ├── httproute.yaml
    ├── pdb.yaml
    ├── hooks-migrate.yaml # Pre-upgrade DB migration Job
    └── NOTES.txt         # Post-install operator instructions
```

**Five Go Templating Patterns Every Production Engineer Must Know:**
1. **`include` + `nindent` (Never `template`):** `template` outputs raw text and cannot be piped. Always use `{{- include "payments.labels" . | nindent 4 }}`.
2. **Preserve Root Scope (`$`):** Inside `range` or `with` blocks, `.` changes to the loop item! Reference root values via `$.Values.global.env` or `$.Release.Namespace`.
3. **Fail Fast on Missing Secrets/Hosts:** Use `{{ required "A valid host is required!" .Values.gateway.host }}` plus `values.schema.json`.
4. **Auto-Roll Pods When a ConfigMap Changes (Checksum Annotation):** Kubernetes does *not* restart Pods when a ConfigMap changes. Embed a SHA-256 hash of the ConfigMap template into Pod annotations so any config edit triggers a clean RollingUpdate:

```yaml
# Inside templates/deployment.yaml -> spec.template.metadata.annotations:
annotations:
  checksum/config: {{ include (print $.Template.BasePath "/configmap.yaml") . | sha256sum }}
```

5. **Helm Hooks (Database Migration Pattern):** Run a one-off `Job` *before* upgrading the app pods, ordered by weight and auto-cleaned on success:

```yaml
metadata:
  name: {{ include "payments.fullname" . }}-db-migrate
  annotations:
    "helm.sh/hook": pre-install,pre-upgrade
    "helm.sh/hook-weight": "-5"
    "helm.sh/hook-delete-policy": before-hook-creation,hook-succeeded
```

## 5.3 Helm vs. Kustomize: Trade-Off Matrix

| Dimension | Helm (Templating + Packaging) | Kustomize (Overlay Patching, Built into `kubectl`) |
| :--- | :--- | :--- |
| **Core Approach** | Go templates (`{{ .Values.x }}`) rendering YAML | Patch-based (`base/` + `overlays/{dev,staging,prod}/`) |
| **Valid YAML Before Render?** | No (template syntax breaks raw linters) | **Yes**—every base and patch is valid Kubernetes YAML |
| **Package Distribution** | Excellent (versioned OCI charts, dependencies) | Weak (Git URLs/subdirs; no release history) |
| **Third-Party Software** | **Industry Standard** (Prometheus, Cilium, Cert-Manager) | Rarely distributed as Kustomize-only |
| **Environment Drift Clarity** | Can get messy with deeply nested `if/else` templates | Crystal clear diffs between `staging` and `prod` overlays |
| **Best Practice Combo** | **Helm** for reusable & third-party OCI charts | **Kustomize** (or Argo CD multi-source) for per-environment overlays & org patches |

## 5.4 GitOps Mastery with Argo CD & Flux

**The Push CI/CD Problem:** Traditional pipelines (`GitHub Actions -> kubectl apply / helm upgrade`) require giving your CI runner **cluster-admin credentials** to production, cannot detect manual `kubectl edit` drift after the pipeline finishes, and fail silently when half a deploy times out.

**The GitOps Pull Model (Argo CD / Flux):**
1. Git is the **single source of truth** (declarative desired state).
2. A controller running **inside** the cluster continuously pulls Git/OCI repos, diffs desired vs. live cluster state, auto-syncs changes, and **self-heals** unauthorized manual mutations.
3. CI only builds/signs container images and opens a PR bumping the image tag in the GitOps config repo—CI never needs production `kubeconfig` credentials!

```text
PUSH CI/CD (Legacy)                  PULL GITOPS (Argo CD / Flux - Modern)
+--------+  cluster-admin  +-----+   +--------+ 1. Build/Sign +---------+
| CI/CD  |---------------->| K8s |   | CI/CD  |-------------->| OCI Reg |
| Runner | kubectl / helm  |Prod |   +---+----+               +---------+
+--------+ (No drift heal) +-----+       | 2. Tag PR
                                         v
                                     +--------+ 3. Watch/Pull +---------+
                                     | GitOps |<--------------| Argo CD |
                                     |  Repo  |               | in Prod |
                                     +--------+               +----+----+
                                                                   | 4. Sync
                                                                   v & Heal
                                                              [ K8s API ]
```

**Production Argo CD Superpowers:**
* **`ApplicationSet`:** Dynamically generates dozens/hundreds of `Application` objects from a single template using **Generators** (Git directory generator for monorepos, Cluster generator for deploying addons to every EKS/GKE cluster matching `env=prod`, Matrix generator to combine clusters x apps).
* **Sync Waves (`argocd.argoproj.io/sync-wave: "-1"`):** Orders resource creation cleanly (e.g., Wave `-2`: Namespace & CRDs -> Wave `-1`: ExternalSecrets & DB Migration Hook -> Wave `0`: Deployments & Services -> Wave `+1`: HTTPRoute).
* **Argo Rollouts:** Replaces standard `Deployment` with a `Rollout` CRD supporting automated progressive delivery (Canary 10% -> query Prometheus error rate via `AnalysisTemplate` -> promote to 50% -> 100%, or **auto-abort and rollback** in seconds if p99 latency or 5xx spikes!).
* **Argo CD vs. Flux:** Choose **Argo CD** when developers want a rich RBAC-governed visual UI, ApplicationSets, and multi-cluster hub-and-spoke visibility. Choose **Flux** when you want ultra-lightweight, pure-CRD Kubernetes-native controllers (great for edge fleets and GitOps purists with zero UI attack surface).

---

# Module 6: Autoscaling, Karpenter & FinOps Cost Control

## 6.1 The Four Dimensions of Kubernetes Autoscaling

Real production clusters average only 15–25% CPU utilization when statically sized. Mastering Kubernetes autoscaling means coordinating **four distinct engines** without letting them fight each other:

1. **HPA (Horizontal Pod Autoscaler — `autoscaling/v2`):** Scales Pod **replica count** up/down based on CPU, memory, custom app metrics, or external metrics.
   * *Production Tuning:* Always set `behavior.scaleDown.stabilizationWindowSeconds: 300` (5 min) to prevent traffic-dip flapping, while keeping `scaleUp` fast (`stabilizationWindowSeconds: 0`). Never scale Java/Go apps on raw Memory alone (GC retains heap until pressured, so HPA never scales back down!).
2. **VPA (Vertical Pod Autoscaler) + In-Place Pod Vertical Scaling (GA in K8s 1.35 & 1.38!):**
   * Historically, VPA had to **evict and recreate** your Pod just to change `requests.cpu` or `requests.memory`, causing painful disruption for stateful apps and long-lived WebSockets.
   * **Game-Changer (2025–2026):** **In-Place Pod Vertical Scaling** graduated to **GA in Kubernetes 1.35** (container-level live resize via the `resize` subresource), and **Pod-Level Resources + In-Place Resize** reached **GA in Kubernetes 1.38**! VPA now supports `updateMode: "InPlaceOrRecreate"`, resizing CPU and memory live with **zero container restarts** whenever the node has headroom.
   * *Conflict Rule:* Never point HPA and VPA at the **same metric** (e.g., both targeting CPU)—they will oscillate endlessly. Pair VPA (right-sizing CPU/RAM) with HPA/KEDA scaling on **business RPS or queue depth**.
3. **KEDA (Kubernetes Event-Driven Autoscaling):**
   * Standard HPA can only scale down to `1` replica and struggles with external queue systems.
   * **KEDA** introduces `ScaledObject` (for Deployments/StatefulSets) and `ScaledJob` (for batch workers) with 65+ built-in scalers (Kafka consumer lag, AWS SQS, RabbitMQ, Prometheus PromQL, Cron, HTTP). It scales workloads **all the way to zero (`0 -> N -> 0`)**, slashing idle staging and async worker bills by 60–80%.
4. **Node Autoscaling: Cluster Autoscaler vs. Karpenter:**

```text
CLUSTER AUTOSCALER (Slow, Rigid)     KARPENTER (Fast, Bin-Packed, Modern)
+---------------------------------+  +----------------------------------+
| Unschedulable Pod (needs 6 vCPU)|  | Unschedulable Pod (needs 6 vCPU) |
|                |                |  |                 |                |
|                v                |  |                 v                |
| Scans static Cloud NodeGroups   |  | Evaluates NodePool constraints   |
| (ASG / MIG: fixed m6i.xlarge)   |  | across 100+ instance types+Spot  |
|                |                |  |                 |                |
|                v                |  |                 v                |
| Calls ASG API -> Slow (2-4 min) |  | Calls EC2 CreateFleet directly   |
| -> Must maintain 10+ rigid ASGs |  | -> Right-sized c7g.2xlarge(~45s) |
| -> Weak bin-pack consolidation  |  | -> Live Consolidation + Drift    |
+---------------------------------+  +----------------------------------+
```

**Why Karpenter Won Production Cloud Kubernetes:**
* **Group-less Provisioning:** Define one declarative `NodePool` (allowed instance families, CPU/arch `amd64`/`arm64` Graviton, Spot + On-Demand fallback, consolidation policy `WhenEmptyOrUnderutilized`). Karpenter picks the cheapest exact-fit VM in ~45 seconds.
* **Continuous Consolidation & Drift:** When traffic drops, Karpenter automatically drains and replaces half-empty large nodes with smaller/cheaper nodes (respecting your PDBs!) and smoothly rolls nodes when AMI patches or K8s upgrades drift.
* **Native Spot Interruption Handling:** Listens to cloud 2-minute Spot interruption SQS/events, immediately cordons/drains the dying node, and launches a replacement before AWS/Azure reclaims the instance.

```yaml
apiVersion: karpenter.sh/v1
kind: NodePool
metadata:
  name: general-compute
spec:
  template:
    spec:
      requirements:
        - key: kubernetes.io/arch
          operator: In
          values: ["arm64", "amd64"]
        - key: karpenter.sh/capacity-type
          operator: In
          values: ["spot", "on-demand"]
        - key: karpenter.k8s.aws/instance-category
          operator: In
          values: ["c", "m", "r"]
        - key: karpenter.k8s.aws/instance-generation
          operator: Gt
          values: ["6"]
      nodeClassRef:
        group: karpenter.k8s.aws
        kind: EC2NodeClass
        name: default
  limits:
    cpu: "400"
    memory: "1600Gi"
  disruption:
    consolidationPolicy: WhenEmptyOrUnderutilized
    consolidateAfter: 1m
```

## 6.2 Multi-Team Guardrails & FinOps Controls

* **`PriorityClass` & Preemption:** Assign tier-0 services (`payments-critical: 100000`) higher priority than batch jobs (`batch-low: 100`). Under node pressure, `kube-scheduler` evicts low-priority batch pods to guarantee immediate capacity for revenue-critical APIs.
* **`ResourceQuota` (Namespace Ceiling):** Caps total requested CPU, memory, GPU, and PVC storage per team namespace so one runaway job cannot bankrupt the cluster.
* **`LimitRange` (Container Defaults):** Automatically injects safe default `requests`/`limits` and blocks oversized containers inside a namespace.
* **Cost Attribution (`OpenCost` / `Kubecost`):** Maps node, Spot, EBS, and cross-AZ egress costs down to `namespace`, `label: team`, and `deployment`—exposing idle waste (often the single largest FinOps win: cross-AZ network transfer costs from missing Topology Aware Routing!).

---

# Module 7: Security, Hardening & Supply Chain Defense

## 7.1 RBAC & Workload Identity (Zero Static Cloud Keys)

Kubernetes enforces **least-privilege authorization** through **RBAC (Role-Based Access Control)**—strictly additive (no "deny" rules; anything not explicitly granted is denied):

```text
+-------------------------------------------------------------------------+
|                    KUBERNETES RBAC AUTHORIZATION MODEL                  |
+-------------------------------------------------------------------------+
|                                                                         |
|   SUBJECT (Who?)            BINDING (Link)           ROLE (What?)       |
|  +-----------------+       +------------------+     +----------------+  |
|  | User / OIDC Grp |------>| RoleBinding      |---->| Role           |  |
|  | (dev-sre-group) |       | (Namespace-only) |     | (1 Namespace)  |  |
|  +-----------------+       +------------------+     | apiGroups: [""]|  |
|                                                     | resources:     |  |
|  +-----------------+       +------------------+     |   ["pods/log"] |  |
|  | ServiceAccount  |------>| ClusterRoleBind  |---->| verbs: ["get"] |  |
|  | (payments-sa)   |       | (Cluster-wide)   |     +----------------+  |
|  +-----------------+       +------------------+                         |
|                                                                         |
|  * Rule: NEVER bind default ServiceAccount or grant cluster-admin to    |
|    app pods. Always set automountServiceAccountToken: false if unused!  |
+-------------------------------------------------------------------------+
```

**Projected ServiceAccount Tokens & Cloud Workload Identity:**
* Never create long-lived static ServiceAccount Secret tokens or inject static `AWS_ACCESS_KEY_ID` keys into pods!
* Kubernetes mounts **short-lived, audience-bound, auto-rotated JWTs** (and **node-bound** in K8s 1.33+ to mitigate stolen token replay).
* **Cloud OIDC Federation** (**AWS EKS Pod Identity / IRSA**, **GCP Workload Identity**, **Azure Workload Identity**) exchanges that Pod JWT for temporary cloud STS credentials scoped strictly to one IAM Role (e.g., `payments-sa` can *only* read `s3://payments-ledger`).

## 7.2 Pod Security Hardening & User Namespaces (GA in K8s 1.36)

Kubernetes enforces **Pod Security Standards (PSS)** natively via namespace labels (`pod-security.kubernetes.io/enforce: restricted` alongside `audit` and `warn`):
* **Privileged:** Unrestricted (only for CNI/CSI system DaemonSets).
* **Baseline:** Blocks known privilege escalations (`hostNetwork`, `hostPID`, `privileged: true`).
* **Restricted (Production Default):** Enforces non-root execution, drops all Linux capabilities, enforces seccomp `RuntimeDefault`, and blocks privilege escalation.

**Huge 2026 Security Milestone — User Namespaces for Pods (GA in K8s 1.36):**
Setting `spec.hostUsers: false` maps container UIDs (`0..65535`) to completely isolated unprivileged host UIDs (e.g., `1000000..1065535`). Even if an attacker exploits a zero-day container breakout as `root` inside the container, they have **zero root privileges on the Linux host**! Pair this with `SupplementalGroupsPolicy: Strict` (**GA in K8s 1.35**) to block image `/etc/group` group-smuggling attacks.

```yaml
spec:
  hostUsers: false # User Namespaces GA (K8s 1.36): rootless host UID isolation
  automountServiceAccountToken: false
  securityContext:
    runAsNonRoot: true
    runAsUser: 10001
    runAsGroup: 10001
    fsGroup: 10001
    supplementalGroupsPolicy: Strict # GA (K8s 1.35)
    seccompProfile:
      type: RuntimeDefault
  containers:
    - name: api
      image: ghcr.io/org/payments-api@sha256:9f86d081884c7d659a2feaa0...
      securityContext:
        allowPrivilegeEscalation: false
        readOnlyRootFilesystem: true
        capabilities:
          drop: ["ALL"]
```

## 7.3 Admission Control: In-Process CEL vs. Kyverno / OPA Gatekeeper

* **Built-In CEL Admission Policies (The Modern Default):**
  * **`ValidatingAdmissionPolicy` (GA in K8s 1.30)** and **`MutatingAdmissionPolicy` (GA in K8s 1.36)** run Common Expression Language (CEL) policies **directly inside `kube-apiserver`**.
  * *Why Platform Teams Love Them:* Sub-millisecond evaluation, zero external webhook servers to manage, zero TLS cert rotation outages, and **zero chicken-and-egg control-plane boot deadlocks**!
* **Kyverno & OPA Gatekeeper:** Still essential when you need capabilities beyond in-process CEL—such as **verifying Cosign/Sigstore container image signatures**, generating downstream resources (auto-creating a default `NetworkPolicy` whenever a new Namespace is created), or auditing existing cluster state continuously.

```yaml
apiVersion: admissionregistration.k8s.io/v1
kind: ValidatingAdmissionPolicy
metadata:
  name: block-latest-image-tag
spec:
  failurePolicy: Fail
  matchConstraints:
    resourceRules:
      - apiGroups: ["apps"]
        apiVersions: ["v1"]
        operations: ["CREATE", "UPDATE"]
        resources: ["deployments"]
  validations:
    - expression: "object.spec.template.spec.containers.all(c, !c.image.endsWith(':latest'))"
      message: "Mutable ':latest' tags are forbidden; pin a version or @sha256 digest."
```

## 7.4 Runtime Security (Falco vs. Tetragon) & Supply Chain Defense

Even hardened containers can suffer application-layer RCEs (like Log4Shell). Defend both **before deploy** and **at runtime**:
1. **Minimal Base Images:** Ship **Distroless**, **Chainguard / Wolfi**, or scratch images—no `bash`, `curl`, `apt`, or `apk` inside production containers, slashing CVEs by 90%+.
2. **SBOM + Signing + Pinning:** Generate an SPDX/CycloneDX **SBOM** (`syft`), scan in CI (`trivy`), sign images keylessly via GitHub OIDC with **Sigstore / Cosign**, verify signatures at admission via Kyverno, and pin production manifests to immutable `@sha256:` digests.
3. **eBPF Runtime Security:**
   * **Falco (CNCF Graduated):** Deep behavioral syscall **detection** engine—alerts SIEM/Slack the instant a container spawns `/bin/sh`, reads `/etc/shadow`, or opens an unexpected outbound reverse shell.
   * **Tetragon (Cilium Project):** Kernel-level eBPF observability + **synchronous in-kernel enforcement**—can `SIGKILL` a malicious process or block an unauthorized binary execution *before the syscall even returns to userspace*!

## 7.5 Multi-Tenancy Architecture Trade-Offs

| Isolation Model | Control Plane | Blast Radius & Security | Cost & Ops Overhead | Best Fit |
| :--- | :--- | :--- | :--- | :--- |
| **Soft Multi-Tenancy** (Namespaces + RBAC + NetworkPolicy + Quota) | Shared API server & `etcd` | Medium (shared kernel & CRDs; one noisy tenant can throttle API server) | **Lowest** | Trusted internal engineering teams within one org |
| **Virtual Clusters (`vCluster`)** | Lightweight virtual API server per tenant inside host pods | High (isolated CRDs, RBAC, cluster-admin per tenant; shared worker nodes/optional node isolation) | **Medium** | Self-service dev/staging environments, platform-as-a-service teams |
| **Hard Multi-Tenancy** (Cluster-per-Tenant / Fleet) | Dedicated control plane + VPC + nodes per tenant | **Maximum** (full blast-radius & regulatory isolation) | **Highest** (automate with Cluster API / Crossplane / Argo CD) | Untrusted external SaaS customers, strict PCI/HIPAA boundaries |

---

# Module 8: Production Observability & Day-2 Debugging Playbook

## 8.1 The Modern Cloud-Native Observability Stack

In 2025–2026, **OpenTelemetry (CNCF Graduated)** is the universal telemetry backbone—decoupling your apps from proprietary vendor SDKs across Metrics, Logs, Traces, and Continuous Profiling:

```text
+-------------------------------------------------------------------------+
|              PRODUCTION KUBERNETES OBSERVABILITY PIPELINE               |
+-------------------------------------------------------------------------+
|  [ App Pods (OTel SDK) ]  [ eBPF Auto-Inst (Beyla/Hubble) ]  [ Nodes ]  |
|             |                             |                      |      |
|             +-------------+---------------+----------------------+      |
|                           v  (OTLP gRPC / Prometheus Scrape)            |
|             +---------------------------------------------+             |
|             |   OpenTelemetry Collector (DaemonSet + GW)  |             |
|             |   (Batch, Filter, PII Scrub, K8s Enrich)    |             |
|             +------+----------------+--------------+------+             |
|                    |                |              |                    |
|        +-----------+       +--------+       +------+---------+          |
|        v                   v                v                v          |
|  +-----------+       +-----------+    +-----------+   +------------+    |
|  | Prometheus|       |   Loki /  |    |  Tempo /  |   |  Pyroscope |    |
|  | / Mimir   |       | OpenSearch|    |  Jaeger   |   | (Profiles) |    |
|  | (Metrics) |       |  (Logs)   |    | (Traces)  |   | (CPU/Heap) |    |
|  +-----+-----+       +-----+-----+    +-----+-----+   +-----+------+    |
|        +-------------------+----------------+---------------+           |
|                                    v                                    |
|                  [ Grafana + Alertmanager + PagerDuty ]                 |
+-------------------------------------------------------------------------+
```

**Five Cluster Golden-Signal Metrics to Alert On Immediately:**
1. `etcd_disk_wal_fsync_duration_seconds` (p99 > 25ms = control plane degradation imminent).
2. `apiserver_request_duration_seconds` & `apiserver_current_inflight_requests` (API saturation / Priority & Fairness rejections).
3. `kube_pod_container_status_restarts_total` & `kube_pod_status_phase{phase="Pending"}` (crash loops or stuck scheduling).
4. `container_cpu_cfs_throttled_periods_total / container_cpu_cfs_periods_total` (> 25% = CFS CPU throttling killing p99 latency!).
5. `container_memory_working_set_bytes / kube_pod_container_resource_limits{resource="memory"}` (> 85% = OOMKill risk; note *working_set*, NOT RSS, is what triggers the Linux OOM killer!).

## 8.2 Day-2 Production Troubleshooting Decision Tree

When paged at 3:00 AM, never guess—follow the exact Kubernetes symptom tree:

```text
POD NOT HEALTHY? -> Run: kubectl describe pod <pod> -n <ns>
  |
  +--> Status: Pending
  |      Check "Events" at bottom:
  |      * Insufficient cpu/memory -> Scale nodes / check Karpenter logs
  |      * Didn't match node affinity/taints -> Fix tolerations/nodeSelector
  |      * Unbound Immediate PVC -> Check StorageClass & PVC events
  |      * Exceeded ResourceQuota -> Increase namespace quota
  |
  +--> Status: ImagePullBackOff / ErrImagePull
  |      * Check image tag typo or missing digest
  |      * Verify imagePullSecrets / Cloud IAM ECR/GAR pull permissions
  |      * Check Docker Hub rate limit or arm64 vs amd64 arch mismatch
  |
  +--> Status: CreateContainerConfigError
  |      * Referenced ConfigMap or Secret key does not exist in namespace
  |
  +--> Status: CrashLoopBackOff -> Run: kubectl logs <pod> --previous
  |      Check "Last State -> Exit Code":
  |      * Exit 137 (SIGKILL) -> OOMKilled! Raise memory limit or fix leak
  |      * Exit 143 (SIGTERM) -> Graceful kill (often failing livenessProbe!)
  |      * Exit 1 / 2         -> App startup bug, bad env var, DB unreachable
  |      * Exit 126 / 127     -> Bad entrypoint binary or non-exec perms
  |
  +--> Status: Running, Ready 0/1 (or 502/503 Traffic Errors)
         * Check readinessProbe path/port & app startup latency
         * Run: kubectl get endpointslices -l kubernetes.io/service-name=<svc>
           (Empty endpoints? Service selector != Pod labels!)
         * Verify Service targetPort == containerPort
         * Check NetworkPolicy drops (Hubble UI / Cilium monitor) & CoreDNS
```

## 8.3 Debugging Distroless Containers (`kubectl debug` & Node Logs)

Because production containers use **Distroless** images (no `sh`, `curl`, `tcpdump`, or `dig`), `kubectl exec -it` will fail. Use **Ephemeral Containers** to attach a sidecar debugging toolkit sharing the target container's exact PID and Network namespaces:

```bash
# 1. Attach netshoot directly to a running distroless pod's network & process namespace
kubectl debug -it payments-api-7d8f9-x2k9p -n prod-payments \
  --image=nicolaka/netshoot --target=api

# 2. Clone a CrashLooping pod with an overridden command to inspect its filesystem
kubectl debug payments-api-7d8f9-x2k9p -n prod-payments \
  -it --copy-to=debug-clone --container=api -- sh

# 3. Debug an unhealthy Worker Node directly (no SSH bastion required!)
kubectl debug node/ip-10-0-42-19.ec2.internal -it --image=ubuntu

# 4. Node Log Query (GA in K8s 1.36): fetch kubelet/containerd systemd logs via API
kubectl get --raw "/api/v1/nodes/worker-1/proxy/logs/?query=kubelet"
```

---

# Module 9: 2025–2026 Kubernetes Releases, AI/GPU Workloads & Ecosystem Trends

## 9.1 Kubernetes Release Timeline & Headline Milestones (v1.32 – v1.38)

Kubernetes ships three minor releases per year. Here are the high-impact production features that landed across **2025–2026**:

| Version (Codename) | Release Date | Headline Production Features (GA / Major Beta) |
| :--- | :--- | :--- |
| **v1.32** *(Penelope)* | Dec 2024 | **StatefulSet Auto-Remove PVC (GA)**; **PreStop `sleep` action (GA)**; DRA Beta; Single-Process OOM Kill Alpha |
| **v1.33** *(Octarine)* | Apr 2025 | **Native Sidecar Containers (GA)**; Node-bound ServiceAccount tokens; **In-Place Pod Vertical Scaling (Beta)**; **Coordinated Leader Election (Beta, KEP-4355)** |
| **v1.34** *(Of Wind & Will)* | Aug 2025 | **Dynamic Resource Allocation (DRA) Core `resource.k8s.io/v1` (GA)**; Device Health Status (Alpha); KYAML output dialect (Alpha) |
| **v1.35** *(Timbernetes)* | Dec 2025 | **In-Place Pod Vertical Scaling (GA)**; **`SupplementalGroupsPolicy: Strict` (GA)**; Native Gang Scheduling (`PodGroup`) Alpha; OCI Image Volume Source default-on |
| **v1.36** *(Haru)* | Apr 2026 | **User Namespaces `hostUsers: false` (GA)**; **`MutatingAdmissionPolicy` CEL (GA)**; **DRA Prioritized Alternatives (GA)**; **Node Log Query (GA)**; **Volume Group Snapshot (GA)** |
| **v1.37** *(Garhwal)* | Aug 2026 | **DRA Extended Resources (GA)**; `nftables` kube-proxy momentum; resilient API Watch Cache initialization |
| **v1.38** *(Lotus of the Heart)* | Dec 2026 | **Pod-Level Resources & In-Place Resize (GA)**; **`kuberc`** client preference file (GA); native WebSockets for `kubectl` streaming (GA) |

## 9.2 Kubernetes as the Operating System for AI & GPU Workloads

Traditional Kubernetes treated GPUs as dumb opaque integers (`nvidia.com/gpu: 1`) via static Device Plugins—unable to slice GPUs cleanly, match NVLink topologies, co-schedule 64 training pods atomically, or route LLM prompts intelligently. In 2025–2026, four CNCF/Kubernetes pillars solved AI at scale:

1. **Dynamic Resource Allocation (DRA — Core GA in 1.34, Prioritized Fallback GA in 1.36):**
   * Replaces legacy Device Plugins with declarative CRDs: `DeviceClass` (hardware profiles like NVIDIA H100 MIG slices or RDMA NICs), `ResourceSlice` (live per-node hardware inventory), and `ResourceClaim` (workload request).
   * Enables **GPU slicing (MIG/MPS)**, cross-container device sharing, structured attribute filtering (VRAM >= 80 GB, driver version, NVLink domain), and **Prioritized Alternatives** (request an H100 first, automatically fall back to an A100 if unavailable!).
2. **Kueue & Native Gang Scheduling (`PodGroup`):**
   * **The Distributed Training Deadlock:** If a 16-GPU PyTorch training job only gets 12 pods scheduled, those 12 GPUs sit idle burning $40/hr waiting for the remaining 4 forever!
   * **Kueue** is the CNCF-standard Kubernetes-native job queueing engine (`ClusterQueue`, `LocalQueue`, `ResourceFlavor`, `Cohort`). It holds jobs suspended until **all** required GPUs are available (all-or-nothing gang scheduling), enables cross-team quota borrowing with fair preemption, and supports topology-aware scheduling (placing pods inside the same InfiniBand/NVLink rack).
3. **LeaderWorkerSet (LWS):**
   * Standard `Deployment` and `StatefulSet` cannot manage **multi-node LLM inference** where a single 405B-parameter model is sharded across 2–4 GPU nodes (1 Leader pod running the vLLM/TensorRT-LLM API + N Worker pods holding tensor-parallel shards). **LWS** manages each multi-node replica group as a single atomic unit with unified scaling, rolling updates, and co-located topology.
4. **Gateway API Inference Extension (`InferencePool` v1 GA):**
   * Standard round-robin load balancing destroys LLM latency because one prompt takes 50ms while another takes 30s and saturates GPU KV-cache.
   * The **Gateway API Inference Extension** pairs Envoy/Istio/kgateway with an **Endpoint Picker (EPP)** (`ext-proc`) inspecting real-time vLLM/SGLang metrics—routing requests by **LoRA adapter**, **KV-cache prefix affinity**, and **lowest waiting queue depth**!

```text
+-------------------------------------------------------------------------+
|       AI-ERA LLM INFERENCE ROUTING (GATEWAY API INFERENCE EXT.)         |
+-------------------------------------------------------------------------+
|                                                                         |
|  Client Prompt (model: llama-70b-lora-fin, 8k tokens)                   |
|           |                                                             |
|           v                                                             |
|  +-----------------------+    ext-proc RPC    +----------------------+  |
|  | Gateway (Envoy/Istio) |<------------------>| Endpoint Picker(EPP) |  |
|  | (HTTPRoute -> Pool)   |  "Pick Pod-2: warm | Scrapes vLLM metrics:|  |
|  +-----------+-----------+   KV-cache + low   | * Running queue depth|  |
|              |               queue + LoRA!"   | * KV-cache % usage   |  |
|              |                                | * Loaded LoRA models |  |
|              v  InferencePool (v1 GA)         +----------------------+  |
|  +-------------------+   +-------------------+   +-------------------+  |
|  | GPU Pod 1 (Busy)  |   | GPU Pod 2 (PICKED)|   | GPU Pod 3 (Cold)  |  |
|  | Queue: 14, KV:92% |   | Queue: 2, KV: 45% |   | Queue: 6, No LoRA |  |
|  +-------------------+   +-------------------+   +-------------------+  |
+-------------------------------------------------------------------------+
```

## 9.3 WebAssembly (`SpinKube`) & Platform Engineering (`Crossplane v2` + `Backstage`)

* **WebAssembly on Kubernetes (`SpinKube`):** Runs sandboxed, portable **Wasm** serverless components alongside Linux containers using `containerd-shim-spin`. Cold starts drop from seconds to **< 1 millisecond** with 10x higher density—ideal for edge compute, multi-tenant plugin execution, and bursty HTTP microservices.
* **Crossplane v2 (CNCF Graduated):** Turns Kubernetes into a universal cloud + application control plane. **Crossplane v2** made Composite Resources (`XR`s) **namespaced by default** (vastly cleaner multi-tenancy/RBAC), supports composing **both cloud infra (RDS, S3, IAM) and native K8s resources** in one platform API, and uses Go/Python/CEL **Composition Functions** for full day-2 automation.
* **Backstage Internal Developer Portals (IDP):** Gives application developers a golden-path self-service UI ("Provision Payment Microservice + Postgres + Argo CD + Dashboards in 2 minutes") backed by **Crossplane v2** and **GitOps** under the hood—so developers ship safely without writing 800 lines of raw YAML.

---

# Module 10: Production `kubectl` & `helm` Cheat Sheet + Staff-Level Interview Q&As

## 10.1 High-Signal `kubectl` & `helm` Production Commands

```bash
# --- KUBECTL DIAGNOSTICS & TRIAGE ---
# List all non-Running/Completed pods across the entire cluster
kubectl get pods -A --field-selector=status.phase!=Running,status.phase!=Succeeded

# Sort pods by restart count (spot flapping workloads instantly)
kubectl get pods -A --sort-by='.status.containerStatuses[0].restartCount'

# Sort cluster events chronologically (critical for incident timelines)
kubectl get events -n prod-payments --sort-by='.lastTimestamp'

# Check real-time CPU & Memory consumption (requires metrics-server)
kubectl top pods -n prod-payments --containers --sort-by=memory
kubectl top nodes --sort-by=cpu

# Inspect exact Pod IP, Node, QoS Class, and Termination Reason in one shot
kubectl get pods -n prod-payments -o custom-columns=\
NAME:.metadata.name,NODE:.spec.nodeName,IP:.status.podIP,QOS:.status.qosClass,\
RESTARTS:.status.containerStatuses[0].restartCount,\
LAST_REASON:.status.containerStatuses[0].lastState.terminated.reason

# Safe dry-run + diff before applying any manifest
kubectl diff -f deployment.yaml
kubectl apply --server-side --dry-run=server -f deployment.yaml

# Safely drain a node for maintenance (respects PDBs & skips DaemonSets)
kubectl drain worker-node-3 --ignore-daemonsets --delete-emptydir-data --timeout=5m

# Verify exact RBAC permissions for a ServiceAccount before debugging 403s
kubectl auth can-i get secrets -n prod-payments \
  --as=system:serviceaccount:prod-payments:payments-sa

# --- HELM v4 PRODUCTION LIFECYCLE ---
# Render templates locally and lint strictly before touching a cluster
helm lint ./payments-chart -f values-prod.yaml
helm template payments ./payments-chart -f values-prod.yaml --validate

# Preview exact live cluster diff (via helm-diff plugin) before upgrading
helm diff upgrade payments oci://ghcr.io/org/charts/payments --version 1.4.0 \
  -n prod-payments -f values-prod.yaml

# Safe atomic/rollback-enabled upgrade with kstatus waiting & timeout
helm upgrade --install payments oci://ghcr.io/org/charts/payments \
  --version 1.4.0 -n prod-payments --create-namespace \
  -f values-prod.yaml --wait --timeout 5m --rollback-on-failure

# Inspect release history & roll back instantaneously to revision 6
helm history payments -n prod-payments
helm rollback payments 6 -n prod-payments --wait

# Package and push chart to an OCI registry
helm package ./payments-chart
helm push payments-1.4.0.tgz oci://ghcr.io/org/charts
```

## 10.2 12 Staff-Level Kubernetes Architecture & Production Interview Q&As

1. **Q: Why does a RollingUpdate still drop ~0.5% of requests (`502/503`) even with `maxUnavailable: 0` and working readiness probes?**
   * **A:** Endpoint removal and container shutdown happen **asynchronously**. `kubelet` sends `SIGTERM` at `t=0`, while `EndpointSlice` updates take 1–5s to propagate to `kube-proxy`/Cilium/cloud load balancers across all nodes. Fix it with a `preStop` `sleep: 10` hook (native GA in K8s 1.32), keep serving existing/lingering traffic during `preStop`, then drain in-flight requests cleanly on `SIGTERM` within `terminationGracePeriodSeconds`.

2. **Q: Why do many senior SRE teams set `requests.memory == limits.memory` but omit `limits.cpu`?**
   * **A:** Memory is incompressible—oversubscribing causes unpredictable node-level OOM evictions (`Exit 137`). CPU is compressible—setting `limits.cpu` enforces a rigid 100ms Linux CFS quota (`cpu.max`), causing multi-threaded bursty apps (JVM GC, Go goroutines) to burn their budget in 20ms and stall for 80ms even on an idle host. Setting `requests.cpu` guarantees proportional CPU sharing (`cpu.weight`) under contention without artificial throttling.

3. **Q: Explain how `etcd` Raft consensus behaves if 2 out of 5 control-plane nodes fail vs. 2 out of 3.**
   * **A:** Quorum is `(N/2)+1`. A 5-node `etcd` cluster needs 3 nodes, so it survives 2 failures with full read/write availability. A 3-node cluster needs 2 nodes; losing 2 loses quorum—the cluster freezes all writes (no new scheduling, scaling, or rollouts), though **existing Pods on worker nodes continue running** because the data plane is decoupled from the control plane.

4. **Q: Why did `kube-proxy` with `iptables` struggle at 10,000 Services, and how does Cilium eBPF fix it?**
   * **A:** `iptables` evaluates rules linearly (`O(N)`) and rewrites the entire rule table on updates. Cilium replaces `kube-proxy` by attaching verified eBPF programs directly to Linux socket (`cgroup/connect`) and network (`XDP`/`TC`) hooks, performing `O(1)` BPF hash-map lookups to translate ClusterIP -> Pod IP right at connection time while bypassing Netfilter entirely.

5. **Q: `kubernetes/ingress-nginx` hit EOL in March 2026—what is your migration strategy?**
   * **A:** Migrate to **Gateway API** (`GatewayClass`, `Gateway`, `HTTPRoute`, `ReferenceGrant`) backed by an active implementation (Envoy Gateway, Istio, Cilium, or NGINX Gateway Fabric). Replace brittle `nginx.ingress` snippet annotations with native Gateway API filters, `BackendTLSPolicy`, and weighted traffic splits, using `ingress2gateway` to automate initial manifest translation and running dual gateways with DNS weighted cutover.

6. **Q: Why did CoreDNS latency spike 5x when our service started calling an external SaaS API?**
   * **A:** The default `ndots:5` in `/etc/resolv.conf`. Any hostname with fewer than 5 dots (like `api.partner.com`) triggers 4 sequential search-domain lookups inside `cluster.local` before finally resolving externally. Fix via `NodeLocal DNSCache`, `ndots:2` in `dnsConfig`, or trailing-dot FQDNs.

7. **Q: How does Helm v4 solve the classic Helm + Argo CD / HPA field-conflict problem?**
   * **A:** Helm v3 used client-side 3-way strategic merge patches that clobbered fields mutated by HPA or Argo CD. Helm v4 natively adopts **Server-Side Apply (SSA)**, where `kube-apiserver` tracks field-level `managedFields` ownership per manager and surfaces explicit conflicts rather than silently overwriting live cluster state.

8. **Q: When would you pick Karpenter over Cluster Autoscaler, and how do you prevent Karpenter consolidation from causing outages?**
   * **A:** Pick Karpenter for cloud clusters needing sub-minute scaling, Spot/On-Demand/Graviton diversity, and automatic bin-packing consolidation without maintaining dozens of static ASGs. Protect availability by defining accurate **PodDisruptionBudgets (`minAvailable`)**, `topologySpreadConstraints` across AZs, `karpenter.sh/do-not-disrupt: "true"` annotations on non-checkpointed batch jobs, and `preStop` graceful shutdown hooks.

9. **Q: Compare Istio Ambient Mesh vs. traditional sidecar meshes.**
   * **A:** Sidecar meshes inject one Envoy container into every Pod (high memory/CPU tax and painful fleet restarts for Envoy CVE patches). Istio Ambient Mesh (GA) moves L4 mTLS/SPIFFE into a shared Rust `ztunnel` DaemonSet per node (cutting overhead up to 90%) and deploys L7 Envoy `waypoint` proxies only for namespaces/services that actually need L7 routing or policies.

10. **Q: How do Kubernetes 1.36's User Namespaces and `MutatingAdmissionPolicy` change cluster security?**
    * **A:** **User Namespaces (`hostUsers: false`, GA in 1.36)** isolate container UID 0 to an unprivileged host UID, neutralizing container-escape root exploits. **`MutatingAdmissionPolicy` (GA in 1.36)** executes CEL mutations natively inside `kube-apiserver`, eliminating the latency, TLS lifecycle, and availability risks of external mutating admission webhooks.

11. **Q: How do you run a 405B LLM inference service and distributed GPU training jobs efficiently on Kubernetes in 2026?**
    * **A:** Use **DRA** (`resource.k8s.io/v1` GA) for GPU slicing and prioritized fallback (`H100 -> A100`), **Kueue** for quota-fair all-or-nothing gang scheduling of training jobs, **LeaderWorkerSet (LWS)** to orchestrate multi-node tensor-parallel inference pods as atomic units, and **Gateway API Inference Extension (`InferencePool` + EPP)** for KV-cache and queue-depth-aware prompt routing.

12. **Q: StatefulSet vs. Kubernetes Operator for running PostgreSQL in production—which do you choose?**
    * **A:** A raw `StatefulSet` only gives you stable hostnames and sticky PVCs—it does **not** know how to promote a PostgreSQL replica on primary failure, run `pg_basebackup`, manage PITR WAL archiving, or perform major-version upgrades. For mission-critical databases on K8s, use a battle-tested **Operator** (like **CloudNativePG** or **Strimzi** for Kafka) that encodes Day-2 operational runbooks into a reconciliation controller—or use a managed cloud DB (RDS/Cloud SQL) provisioned declaratively via **Crossplane v2**.
