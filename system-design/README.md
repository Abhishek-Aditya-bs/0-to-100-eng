# System Design (HLD & LLD)

← [0-to-100-eng](../README.md)

105 interview-ready System Design & Concurrency LLD guides across 10 domains.

**Jump to:** [01 FinTech](#01-fintech-banking-trading--payments) · [02 Data](#02-data-platforms-lakehouse--streaming) · [03 Storage & Security](#03-backup-security-storage--infra) · [04 SaaS](#04-multi-tenant-saas--workflows) · [05 E-Commerce](#05-e-commerce-inventory--logistics) · [06 Collab & Media](#06-real-time-collaboration--media) · [07 Social & Geo](#07-messaging-social-search--geospatial) · [08 Core Distributed](#08-core-distributed-systems) · [09 AI & LLM](#09-ai-llm-rag--agentic-systems) · [10 LLD](#10-lld--concurrency)

<details>
<summary><strong>Company Focus Quick-Index</strong></summary>

| Company | Primary Focus Areas |
| :--- | :--- |
| **Goldman Sachs** | Low-latency trading, FX pricing, event streams, multi-region sync, concurrency LLD |
| **JPMorgan Chase** | Idempotent payments, double-entry ledgers, auditability, enterprise docs, resiliency |
| **Apple** | Offline-first sync, privacy/E2EE, device constraints, Apple Pay fraud, media & messaging |
| **Intuit** | Peak fintech/tax traffic, RBAC/schema scaling, notifications, AI/RAG guardrails |
| **Salesforce** | Multi-tenancy & noisy neighbors, metadata engines, job schedulers, event buses |
| **Walmart** | Omnichannel inventory, flash-sale checkout, order routing, SKU search, CQRS |
| **Adobe** | Real-time collaboration (OT/CRDT), large binary DAM pipelines, GenAI rendering |
| **Rubrik** | TB-scale file transfer, immutable backup/dedup, telemetry pipelines, concurrency |
| **Databricks** | Lakehouse/ACID on S3, metadata governance, streaming ingestion, shuffle/compute |
| **Amazon** | Subscriptions/billing, logistics/lockers, e-commerce scale, S3/SQS/CDN |
| **Microsoft** | Enterprise licensing, Teams/chat, tamper detection, Top-K analytics, Copilot RAG |
| **Google** | Web-scale search, Docs/Drive/Maps/YouTube, monitoring, batch & multimodal AI |
| **Meta / Uber / Netflix / Stripe** | Social feeds, geospatial dispatch, video transcoding, webhooks, ledgers & payouts |

</details>

---

## 01. FinTech, Banking, Trading & Payments

| # | Problem | Companies |
| :---: | :--- | :--- |
| 01 | [Global Payment Network & Card Authorization (Visa)](01-fintech-banking-trading-payments/01-global-payment-network-card-authorization.md) | JPMorgan, Goldman, Apple, Stripe, Amazon |
| 02 | [Idempotent Payment Processing Gateway](01-fintech-banking-trading-payments/02-idempotent-payment-processing-gateway.md) | JPMorgan, Goldman, Stripe, Amazon, Intuit |
| 03 | [Recurring Billing & Subscription Management](01-fintech-banking-trading-payments/03-recurring-billing-subscription-management.md) | Amazon, Intuit, Adobe, Salesforce, Microsoft |
| 04 | [Distributed Double-Entry Financial Ledger](01-fintech-banking-trading-payments/04-distributed-double-entry-financial-ledger.md) | JPMorgan, Goldman, Stripe, Intuit, Microsoft |
| 05 | [Real-Time FX Pricing, Rate-Lock & Conversion](01-fintech-banking-trading-payments/05-realtime-fx-pricing-rate-lock-conversion-engine.md) | Goldman, JPMorgan, Stripe |
| 06 | [Low-Latency Stock/FX Order Matching Engine](01-fintech-banking-trading-payments/06-low-latency-order-matching-engine-order-book.md) | Goldman, JPMorgan |
| 07 | [Real-Time Market Data Ingestion & Distribution](01-fintech-banking-trading-payments/07-realtime-market-data-ingestion-distribution-pipeline.md) | Goldman, JPMorgan |
| 08 | [Automated Trade Reconciliation Pipeline](01-fintech-banking-trading-payments/08-automated-trade-reconciliation-pipeline.md) | Goldman, JPMorgan |
| 09 | [Real-Time Payment Fraud Detection (Apple Pay)](01-fintech-banking-trading-payments/09-realtime-payment-fraud-detection-risk-scoring.md) | Apple, JPMorgan, Goldman, Stripe, Amazon |
| 10 | [Offline / Intermittent Connectivity Payments](01-fintech-banking-trading-payments/10-offline-intermittent-payment-system.md) | Apple, Walmart, Amazon |
| 11 | [Cross-Border Payment & Settlement (ISO 20022 / SWIFT)](01-fintech-banking-trading-payments/11-cross-border-payment-settlement-iso20022-swift.md) | JPMorgan, Goldman, Stripe |
| 12 | [UPI / Real-Time P2P Transfer System](01-fintech-banking-trading-payments/12-upi-realtime-p2p-transfer-system.md) | Microsoft, JPMorgan, Amazon, Google |
| 13 | [Merchant Payout & Batch Disbursement](01-fintech-banking-trading-payments/13-merchant-payout-batch-disbursement-system.md) | Stripe, Intuit, Amazon, JPMorgan |
| 14 | [High-Scale Tax Filing & Transaction Pipeline](01-fintech-banking-trading-payments/14-high-scale-tax-filing-financial-transaction-pipeline.md) | Intuit, JPMorgan |
| 15 | [Immutable Financial Audit Trail & Retention](01-fintech-banking-trading-payments/15-immutable-financial-audit-trail-regulatory-retention.md) | JPMorgan, Goldman, Intuit, Salesforce |
| 16 | [Fleet Insurance / Bulk Policy Onboarding](01-fintech-banking-trading-payments/16-fleet-insurance-bulk-enterprise-policy-onboarding.md) | JPMorgan, Salesforce |

## 02. Data Platforms, Lakehouse & Streaming

| # | Problem | Companies |
| :---: | :--- | :--- |
| 17 | [ACID Storage on Object Storage (Delta Lake)](02-data-platforms-lakehouse-streaming/17-distributed-acid-transactional-storage-delta-lake.md) | Databricks, Amazon, Microsoft, Google |
| 18 | [Global Metadata & Governance Catalog (Unity Catalog)](02-data-platforms-lakehouse-streaming/18-global-data-metadata-governance-catalog-unity-catalog.md) | Databricks, Salesforce, Microsoft, Google |
| 19 | [Real-Time File Auto-Loader & Streaming Ingestion](02-data-platforms-lakehouse-streaming/19-realtime-file-auto-loader-streaming-ingestion-engine.md) | Databricks, Amazon, Google, Rubrik |
| 20 | [Disaggregated Distributed Shuffle Service (Spark)](02-data-platforms-lakehouse-streaming/20-disaggregated-distributed-shuffle-service-spark.md) | Databricks, Google, Amazon, Microsoft |
| 21 | [Real-Time CDC & Multi-Region Data Sync](02-data-platforms-lakehouse-streaming/21-realtime-cdc-multi-region-data-sync-pipeline.md) | Databricks, Goldman, Amazon, Uber |
| 22 | [Distributed ML Feature Store (Online + Offline)](02-data-platforms-lakehouse-streaming/22-distributed-ml-feature-store-online-offline.md) | Databricks, Uber, Netflix, Google, Meta |
| 23 | [Real-Time Ad Click Aggregation & Deduplication](02-data-platforms-lakehouse-streaming/23-realtime-ad-click-aggregation-deduplication-pipeline.md) | Google, Meta, Amazon, Apple |
| 24 | [Real-Time Top-K Trending / Leaderboard](02-data-platforms-lakehouse-streaming/24-realtime-top-k-trending-leaderboard-system.md) | Microsoft, Google, Amazon, Walmart, Meta |
| 25 | [Log Tailing, Telemetry & Monitoring (Datadog)](02-data-platforms-lakehouse-streaming/25-scalable-log-tailing-telemetry-monitoring-datadog.md) | Rubrik, Google, Microsoft, Amazon, Databricks |
| 26 | [Priority-Based Event Processing & Financial Dashboard](02-data-platforms-lakehouse-streaming/26-realtime-priority-event-processing-financial-dashboard.md) | Goldman, JPMorgan, Databricks |

## 03. Backup, Security, Storage & Infra

| # | Problem | Companies |
| :---: | :--- | :--- |
| 27 | [TB-Scale Fault-Tolerant Distributed File Transfer](03-backup-security-storage-infra/27-terabyte-scale-fault-tolerant-file-transfer-tool.md) | Rubrik, Databricks, Google, Amazon |
| 28 | [Immutable Backup, Deduplication & Rapid Restore](03-backup-security-storage-infra/28-immutable-enterprise-backup-deduplication-rapid-restore.md) | Rubrik, Amazon, Microsoft, Databricks |
| 29 | [Distributed File Integrity & Tamper Detection (Merkle)](03-backup-security-storage-infra/29-distributed-file-integrity-malware-tamper-detection-merkle.md) | Microsoft, Rubrik, Google, Apple |
| 30 | [Distributed Task & Worker Cluster Rebalancer](03-backup-security-storage-infra/30-distributed-task-worker-cluster-rebalancer.md) | Rubrik, Databricks, Google, Amazon |
| 31 | [Cloud Object Storage Service (AWS S3)](03-backup-security-storage-infra/31-cloud-object-storage-service-aws-s3.md) | Amazon, Google, Microsoft, Databricks, Rubrik |
| 32 | [Content Delivery Network (CDN)](03-backup-security-storage-infra/32-content-delivery-network-cdn-from-scratch.md) | Amazon, Netflix, Apple, Google, Adobe |
| 33 | [Global Multi-Region Active-Active Data Sync](03-backup-security-storage-infra/33-global-multi-region-active-active-data-sync.md) | Goldman, Apple, Google, Amazon, Microsoft |
| 34 | [Zero-Downtime Legacy-to-Cloud Migration](03-backup-security-storage-infra/34-zero-downtime-legacy-to-cloud-migration.md) | Salesforce, Intuit, JPMorgan, Amazon |
| 35 | [Distributed File System (GFS / HDFS)](03-backup-security-storage-infra/35-distributed-file-system-gfs-hdfs.md) | Google, Salesforce, Rubrik, Databricks, Microsoft |

## 04. Multi-Tenant SaaS & Workflows

| # | Problem | Companies |
| :---: | :--- | :--- |
| 36 | [Multi-Tenant CRM DB & Noisy-Neighbor Isolation](04-multi-tenant-saas-enterprise/36-multi-tenant-crm-database-query-routing-engine.md) | Salesforce, Microsoft, Intuit, Adobe |
| 37 | [Metadata-Driven App & Dynamic Config Service](04-multi-tenant-saas-enterprise/37-global-metadata-driven-app-dynamic-config-service.md) | Salesforce, Intuit, Microsoft, Google |
| 38 | [Multi-Tenant Resource Quota & Governor Limits](04-multi-tenant-saas-enterprise/38-multi-tenant-resource-quota-governor-limits-service.md) | Salesforce, Amazon, Microsoft, Google |
| 39 | [Global Data & Record Deduplication Service](04-multi-tenant-saas-enterprise/39-global-data-record-deduplication-service.md) | Salesforce, Rubrik, Databricks, Amazon |
| 40 | [Enterprise Software Ordering & Volume Licensing](04-multi-tenant-saas-enterprise/40-enterprise-software-ordering-volume-licensing-service.md) | Microsoft, Adobe, Salesforce |
| 41 | [High-Throughput Event Bus & Reliable Webhooks](04-multi-tenant-saas-enterprise/41-high-throughput-event-bus-reliable-webhook-delivery.md) | Salesforce, Stripe, Amazon, Intuit |
| 42 | [Cross-Org Chained Workflow Orchestration](04-multi-tenant-saas-enterprise/42-cross-org-chained-workflow-task-orchestration-engine.md) | Intuit, Salesforce, Amazon, Microsoft |
| 43 | [Enterprise Secure Document Management & Search](04-multi-tenant-saas-enterprise/43-enterprise-secure-document-management-search-platform.md) | JPMorgan, Adobe, Microsoft, Google |
| 44 | [Fine-Grained RBAC & Permission Evaluation](04-multi-tenant-saas-enterprise/44-fine-grained-rbac-permission-evaluation-system.md) | Intuit, Meta, Salesforce, Databricks, Google |

## 05. E-Commerce, Inventory & Logistics

| # | Problem | Companies |
| :---: | :--- | :--- |
| 45 | [Global Real-Time Omnichannel Inventory](05-ecommerce-retail-inventory-logistics/45-global-realtime-omnichannel-inventory-management.md) | Walmart, Amazon, Apple |
| 46 | [Flash Sale & High-Concurrency Checkout](05-ecommerce-retail-inventory-logistics/46-ecommerce-flash-sale-high-concurrency-checkout.md) | Walmart, Amazon, Intuit, Microsoft |
| 47 | [Omnichannel Order Fulfillment & Routing](05-ecommerce-retail-inventory-logistics/47-omnichannel-order-fulfillment-dynamic-routing.md) | Walmart, Amazon |
| 48 | [E-Commerce Product Catalog, Search & Ranking](05-ecommerce-retail-inventory-logistics/48-ecommerce-product-catalog-search-ranking-system.md) | Walmart, Amazon, Google, Apple |
| 49 | [Real-Time Dynamic Pricing Engine](05-ecommerce-retail-inventory-logistics/49-realtime-dynamic-pricing-engine.md) | Walmart, Amazon, Uber |
| 50 | [Past Order History & Search (CQRS)](05-ecommerce-retail-inventory-logistics/50-ecommerce-past-order-history-search-cqrs.md) | Walmart, Amazon |
| 51 | [Amazon Locker Allocation, Drop-Off & Pickup](05-ecommerce-retail-inventory-logistics/51-amazon-locker-allocation-dropoff-pickup-system.md) | Amazon, Walmart |
| 52 | [Package Delivery Tracking & Proof-of-Delivery](05-ecommerce-retail-inventory-logistics/52-realtime-package-delivery-tracking-proof-of-delivery.md) | Amazon, Walmart, Uber |
| 53 | [Event/Movie Ticket Booking (Ticketmaster)](05-ecommerce-retail-inventory-logistics/53-high-concurrency-event-movie-ticket-booking-system.md) | Apple, Salesforce, Walmart, Adobe, Amazon |
| 54 | [Limited-Inventory Voucher / First-N-Users Allocation](05-ecommerce-retail-inventory-logistics/54-limited-inventory-voucher-first-n-users-allocation.md) | Intuit, Walmart, Amazon, Goldman |

## 06. Real-Time Collaboration & Media

| # | Problem | Companies |
| :---: | :--- | :--- |
| 55 | [Collaborative Document / Vector Editor (Docs / Figma)](06-realtime-collaboration-media-streaming/55-realtime-collaborative-document-vector-editor.md) | Adobe, Google, Microsoft, Amazon |
| 56 | [Cloud Storage & Multi-Device Sync (iCloud / Drive)](06-realtime-collaboration-media-streaming/56-cloud-storage-multi-device-sync-engine.md) | Apple, Google, Adobe, Microsoft, Amazon |
| 57 | [Digital Asset Management (DAM) & Preview Pipeline](06-realtime-collaboration-media-streaming/57-large-scale-digital-asset-management-dam-pipeline.md) | Adobe, Apple, Meta, Google |
| 58 | [Global Video Streaming (YouTube / Netflix)](06-realtime-collaboration-media-streaming/58-global-video-streaming-platform-youtube-netflix.md) | Google, Netflix, Amazon, Apple, Meta |
| 59 | [Distributed Async Video Transcoding Pipeline](06-realtime-collaboration-media-streaming/59-distributed-async-video-transcoding-rendering-pipeline.md) | Netflix, Adobe, Google, Amazon, Meta |
| 60 | [Music & Podcast Streaming with Offline Downloads](06-realtime-collaboration-media-streaming/60-music-podcast-streaming-offline-downloads.md) | Apple, Amazon, Google |
| 61 | [Licensed Live Webinar & Streaming (Twitch / Zoom)](06-realtime-collaboration-media-streaming/61-multi-tier-licensed-live-webinar-streaming-platform.md) | Adobe, Amazon, Microsoft, Apple |
| 62 | [Photo & Short-Video Sharing (Instagram / Reels)](06-realtime-collaboration-media-streaming/62-photo-short-video-sharing-platform-instagram-reels.md) | Meta, Intuit, Google, Apple |

## 07. Messaging, Social, Search & Geospatial

| # | Problem | Companies |
| :---: | :--- | :--- |
| 63 | [Real-Time Distributed Chat (WhatsApp / Teams)](07-messaging-social-search-geospatial/63-realtime-distributed-chat-messaging-whatsapp-teams.md) | Apple, Microsoft, Meta, Google, Amazon |
| 64 | [Social Media News Feed & Timeline (X / Facebook)](07-messaging-social-search-geospatial/64-social-media-news-feed-timeline-generation.md) | Meta, Goldman, Google, Amazon |
| 65 | [Real-Time News Aggregation & Personalization](07-messaging-social-search-geospatial/65-realtime-news-aggregation-personalization-feed.md) | Google, Apple, Meta |
| 66 | [Web-Scale Search Engine (Crawler & Inverted Index)](07-messaging-social-search-geospatial/66-web-scale-search-engine-crawler-inverted-index.md) | Google, Microsoft, Amazon |
| 67 | [Global Low-Latency Typeahead / Autocomplete](07-messaging-social-search-geospatial/67-global-low-latency-typeahead-search-autocomplete.md) | Google, Adobe, Amazon, Walmart, Microsoft |
| 68 | [Ride-Sharing Dispatch & Location Tracking (Uber)](07-messaging-social-search-geospatial/68-ride-sharing-dispatch-realtime-location-tracking-uber.md) | Uber, Google, Amazon, Meta |
| 69 | [Food Delivery Marketplace & ETA Prediction](07-messaging-social-search-geospatial/69-multi-party-food-delivery-marketplace-eta-prediction.md) | Uber, Amazon, Salesforce, Walmart |
| 70 | [Global Navigation, Maps & Traffic Routing](07-messaging-social-search-geospatial/70-global-navigation-maps-realtime-traffic-routing.md) | Google, Apple, Uber |
| 71 | [Proximity & Location Discovery (Yelp / Find My)](07-messaging-social-search-geospatial/71-proximity-location-based-discovery-yelp-find-my.md) | Apple, Salesforce, Uber, Google |
| 72 | [Real-Time Surge Pricing (Sliding Window)](07-messaging-social-search-geospatial/72-realtime-surge-pricing-engine-sliding-window.md) | Uber, Walmart, Amazon |
| 73 | [Distributed Social Graph & Separation (LinkedIn)](07-messaging-social-search-geospatial/73-distributed-social-graph-degree-of-separation-linkedin.md) | Microsoft, Rubrik, Meta, Google |

## 08. Core Distributed Systems

| # | Problem | Companies |
| :---: | :--- | :--- |
| 74 | [Distributed Rate Limiter & API Gateway](08-core-distributed-systems/74-distributed-rate-limiter-api-gateway-multi-region.md) | Apple, Intuit, Adobe, Salesforce, Google, Amazon |
| 75 | [Distributed Task / Delayed Job / Cron Scheduler](08-core-distributed-systems/75-distributed-task-delayed-job-cron-scheduler.md) | Salesforce, Microsoft, Rubrik, Google, Amazon |
| 76 | [Distributed Message Queue / Pub-Sub (Kafka / SQS)](08-core-distributed-systems/76-distributed-message-queue-pub-sub-kafka-sqs.md) | Rubrik, Amazon, Salesforce, Goldman, Microsoft |
| 77 | [Multi-Channel Notification & Alerting](08-core-distributed-systems/77-multi-channel-distributed-notification-alerting-system.md) | Walmart, Intuit, Salesforce, Apple, Amazon |
| 78 | [Distributed Key-Value Store (DynamoDB / Cassandra)](08-core-distributed-systems/78-distributed-key-value-store-dynamodb-cassandra.md) | Amazon, Apple, Google, Databricks, Microsoft |
| 79 | [Distributed In-Memory Cache (Redis / Memcached)](08-core-distributed-systems/79-distributed-in-memory-caching-layer-redis-memcached.md) | Apple, Goldman, Netflix, Salesforce, Amazon |
| 80 | [Globally Distributed Strongly Consistent DB (Spanner)](08-core-distributed-systems/80-globally-distributed-strongly-consistent-db-spanner.md) | Google, Microsoft, Amazon, Goldman |
| 81 | [Distributed Unique ID Generator (Snowflake)](08-core-distributed-systems/81-distributed-unique-id-generator-snowflake.md) | Goldman, JPMorgan, Amazon, Google, Meta |
| 82 | [Distributed Lock Manager & Coordination (etcd / ZK)](08-core-distributed-systems/82-distributed-lock-manager-coordination-zookeeper-etcd.md) | Rubrik, Databricks, Google, Amazon, Salesforce |
| 83 | [Scalable URL Shortener / Pastebin](08-core-distributed-systems/83-scalable-url-shortener-pastebin-service.md) | Intuit, Amazon, Google, Microsoft, Adobe |

## 09. AI, LLM, RAG & Agentic Systems

| # | Problem | Companies |
| :---: | :--- | :--- |
| 84 | [Production ChatGPT / Enterprise LLM Q&A](09-ai-llm-rag-agentic-systems/84-production-chatgpt-enterprise-llm-qa-platform.md) | Google, Microsoft, Amazon, Meta, Apple |
| 85 | [Permission-Aware Enterprise RAG Search](09-ai-llm-rag-agentic-systems/85-permission-aware-enterprise-rag-knowledge-search.md) | Microsoft, Meta, Google, Salesforce, Databricks |
| 86 | [AI Financial Advisory API & Guardrails](09-ai-llm-rag-agentic-systems/86-ai-financial-advisory-classification-api-guardrails.md) | Intuit, JPMorgan, Goldman |
| 87 | [Autonomous Agentic Support & Refunds](09-ai-llm-rag-agentic-systems/87-autonomous-agentic-customer-support-refunds-orchestration.md) | Amazon, Salesforce, Intuit, Microsoft |
| 88 | [Hybrid On-Device + Cloud Voice Assistant (Siri)](09-ai-llm-rag-agentic-systems/88-hybrid-on-device-cloud-voice-ai-assistant-siri.md) | Apple, Google, Amazon |
| 89 | [Real-Time Multimodal Voice/Video/Screen AI](09-ai-llm-rag-agentic-systems/89-realtime-multimodal-voice-video-screen-ai-assistant.md) | Google, Microsoft, Meta, Apple |
| 90 | [GenAI Image Rendering & Caching (Firefly)](09-ai-llm-rag-agentic-systems/90-generative-ai-image-media-rendering-caching-firefly.md) | Adobe, Meta, Google, Apple |
| 91 | [LLM Inference Serving & Continuous Batching](09-ai-llm-rag-agentic-systems/91-llm-inference-serving-continuous-batching-kv-cache.md) | Google, Meta, Amazon, Microsoft, Databricks |
| 92 | [Offline Batch ML Inference Pipeline](09-ai-llm-rag-agentic-systems/92-large-scale-offline-batch-ml-inference-pipeline.md) | Google, Databricks, Amazon, Meta |
| 93 | [Multi-Tenant Long-Document Copilot & Citations](09-ai-llm-rag-agentic-systems/93-multi-tenant-enterprise-copilot-long-document-citations.md) | Microsoft, Adobe, Salesforce, Intuit |
| 94 | [Personalized Recommendation Engine](09-ai-llm-rag-agentic-systems/94-personalized-recommendation-engine-candidate-ranking.md) | Amazon, Netflix, Google, Meta, Walmart |
| 95 | [AI Content Moderation & Multimodal Classification](09-ai-llm-rag-agentic-systems/95-ai-content-moderation-multimodal-classification-pipeline.md) | Meta, Google, Amazon, Adobe, Intuit |

## 10. LLD & Concurrency

| # | Problem | Companies |
| :---: | :--- | :--- |
| 96 | [Concurrent Dependency-Graph Job Scheduler](10-lld-and-concurrency/96-concurrent-dependency-graph-job-scheduler-lld.md) | Rubrik, Adobe, Salesforce, Goldman |
| 97 | [Thread-Safe LRU / LFU Cache with TTL](10-lld-and-concurrency/97-thread-safe-in-memory-lru-lfu-cache-ttl-lld.md) | Goldman, Adobe, Salesforce, Walmart, Apple |
| 98 | [Bounded Blocking Queue & Custom RW Lock](10-lld-and-concurrency/98-thread-safe-bounded-blocking-queue-rw-lock-lld.md) | Rubrik, Goldman, Salesforce, Adobe |
| 99 | [Multi-Level Parking Lot & Contiguous Allocator](10-lld-and-concurrency/99-multi-level-parking-lot-contiguous-resource-allocation-lld.md) | Microsoft, Walmart, Adobe, Amazon, Rubrik |
| 100 | [Shopping Cart, Checkout & Inventory Locking](10-lld-and-concurrency/100-shopping-cart-checkout-inventory-locking-engine-lld.md) | Microsoft, Walmart, Amazon, Adobe |
| 101 | [Extensible Multi-Provider Notification Framework](10-lld-and-concurrency/101-extensible-multi-provider-notification-framework-lld.md) | Walmart, Salesforce, JPMorgan |
| 102 | [Splitwise Expense Sharing & Settlement](10-lld-and-concurrency/102-splitwise-multi-tenant-expense-sharing-settlement-lld.md) | Adobe, Amazon, Intuit, JPMorgan |
| 103 | [Concurrent Elevator Control System](10-lld-and-concurrency/103-concurrent-elevator-control-system-lld.md) | Apple, Amazon, Microsoft, Goldman |
| 104 | [Sliding-Window Rate Limiter & Metrics Aggregator](10-lld-and-concurrency/104-sliding-window-rate-limiter-log-metrics-aggregator-lld.md) | Goldman, Databricks, Rubrik, Apple |
| 105 | [Delivery Partner Matching & Order State Machine](10-lld-and-concurrency/105-delivery-partner-matching-order-state-machine-lld.md) | JPMorgan, Salesforce, Amazon, Uber |
