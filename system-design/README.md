# System Design Questions — Interview Study Guides

[← Back to `0-to-100-eng` Hub](../README.md)

> **Progress:** **105 / 105 (100% Complete!)** — All 10 Domains Published (`01–16` FinTech ✅ · `17–26` Data Platforms ✅ · `27–35` Storage & Security ✅ · `36–44` Multi-Tenant SaaS ✅ · `45–54` E-Commerce ✅ · `55–62` Collab & Media ✅ · `63–73` Social, Search & Geo ✅ · `74–83` Core Distributed Blocks ✅ · `84–95` Modern AI/LLM/RAG ✅ · `96–105` LLD & Concurrency ✅)

Comprehensive, interview-ready System Design & Low-Level Design (LLD) study guides optimized for both desktop and mobile GitHub reading, complete with compact ASCII diagrams (`<= 78` chars wide), data models, API contracts, architectural deep dives, trade-off matrices, failure modes, curveball Q&As, and 30-second quick-recall cheat sheets.

**Quick Jump:** [1. FinTech (16/16)](#1-fintech-banking-trading--payments) · [2. Data Platforms (10/10)](#2-data-platforms-lakehouse-streaming--big-data-infrastructure) · [3. Storage & Security (9/9)](#3-backup-security-storage--core-infrastructure) · [4. Multi-Tenant SaaS (9/9)](#4-multi-tenant-saas-enterprise-platforms--cloud-workflows) · [5. E-Commerce (10/10)](#5-e-commerce-retail-inventory--logistics) · [6. Collab & Media (8/8)](#6-real-time-collaboration-creative-assets--media-streaming) · [7. Social & Geo (11/11)](#7-messaging-social-feeds-search--geospatial-systems) · [8. Distributed Blocks (10/10)](#8-core-distributed-systems-building-blocks) · [9. AI/LLM/RAG (12/12)](#9-modern-ai-llm-rag--agentic-systems-20252026) · [10. LLD (10/10)](#10-high-frequency-low-level-design-lld--concurrency-systems)

## Company Focus Quick-Index

| Company | Primary Focus Areas |
| :--- | :--- |
| **Goldman Sachs** | Ultra-low-latency trading, FX pricing, event streams, multi-region sync, concurrency LLD |
| **JPMorgan Chase** | Idempotent payments, double-entry ledgers, auditability, enterprise docs, resiliency |
| **Apple** | Offline-first sync, privacy/E2EE, device constraints, Apple Pay fraud, media & messaging |
| **Intuit** | High-concurrency fintech/tax spikes, RBAC/schema scaling, notifications, AI/RAG guardrails |
| **Salesforce** | Multi-tenancy & noisy neighbors, metadata-driven engines, job schedulers, event buses |
| **Walmart** | Real-time omnichannel inventory, flash-sale checkout, order routing, SKU search, CQRS |
| **Adobe** | Real-time collaboration (OT/CRDT), large binary DAM pipelines, GenAI rendering, streaming |
| **Rubrik** | TB-scale file transfer, immutable backup/dedup, telemetry pipelines, heavy OS concurrency |
| **Databricks** | Lakehouse/ACID on S3, metadata governance catalogs, streaming ingestion, shuffle/compute |
| **Amazon** | Subscriptions/billing, logistics/lockers, e-commerce scale, AWS primitives (S3/SQS/CDN) |
| **Microsoft** | Enterprise licensing, Teams/chat, tamper detection, Top-K analytics, Copilot RAG, schedulers |
| **Google** | Web-scale search/indexing, Docs/Drive/Maps/YouTube, monitoring, ML batch & multimodal AI |
| **Meta / Uber / Netflix / Stripe** | Social feeds, geospatial dispatch, video transcoding, webhooks, ledgers & payouts |

---

## 1. FinTech, Banking, Trading & Payments

| # | Status | Problem Statement | Companies | Category |
| :---: | :---: | :--- | :--- | :--- |
| 01 | ✅ | [Design a Global Payment Network & Card Authorization System (like Visa)](01-fintech-banking-trading-payments/01-global-payment-network-card-authorization.md) | JPMorgan Chase, Goldman Sachs, Apple, Stripe, Amazon | FinTech & Core Payments |
| 02 | ✅ | [Design an Idempotent Payment Processing Gateway (Handling Retries & Timeouts)](01-fintech-banking-trading-payments/02-idempotent-payment-processing-gateway.md) | JPMorgan Chase, Goldman Sachs, Stripe, Amazon, Intuit | FinTech & Core Payments |
| 03 | ✅ | [Design a Recurring Billing & Subscription Management System](01-fintech-banking-trading-payments/03-recurring-billing-subscription-management.md) | Amazon, Intuit, Adobe, Salesforce, Microsoft | FinTech & Enterprise SaaS |
| 04 | ✅ | [Design a Distributed Double-Entry Financial Ledger & Account Balance Service](01-fintech-banking-trading-payments/04-distributed-double-entry-financial-ledger.md) | JPMorgan Chase, Goldman Sachs, Stripe, Intuit, Microsoft | Core Banking & FinTech |
| 05 | ✅ | [Design a Real-Time Foreign Exchange (FX) Pricing, Rate-Lock & Conversion Engine](01-fintech-banking-trading-payments/05-realtime-fx-pricing-rate-lock-conversion-engine.md) | Goldman Sachs, JPMorgan Chase, Stripe | Investment Banking & FX |
| 06 | ✅ | [Design a Low-Latency Stock/FX Order Matching Engine & Order Book](01-fintech-banking-trading-payments/06-low-latency-order-matching-engine-order-book.md) | Goldman Sachs, JPMorgan Chase | Capital Markets & Trading |
| 07 | ✅ | [Design a High-Throughput Real-Time Market Data Ingestion & Distribution Pipeline](01-fintech-banking-trading-payments/07-realtime-market-data-ingestion-distribution-pipeline.md) | Goldman Sachs, JPMorgan Chase | Capital Markets & Trading |
| 08 | ✅ | [Design an Automated Trade Reconciliation Pipeline (Internal Books vs. Exchanges)](01-fintech-banking-trading-payments/08-automated-trade-reconciliation-pipeline.md) | Goldman Sachs, JPMorgan Chase | Capital Markets & Banking |
| 09 | ✅ | [Design a Real-Time Payment Fraud Detection & Risk Scoring Pipeline (like Apple Pay)](01-fintech-banking-trading-payments/09-realtime-payment-fraud-detection-risk-scoring.md) | Apple, JPMorgan Chase, Goldman Sachs, Stripe, Amazon | FinTech Security & Risk |
| 10 | ✅ | [Design a Payment System Working Under Offline / Intermittent Connectivity](01-fintech-banking-trading-payments/10-offline-intermittent-payment-system.md) | Apple, Walmart, Amazon | Edge FinTech & Payments |
| 11 | ✅ | [Design a Cross-Border Payment & Settlement Architecture (ISO 20022 / SWIFT)](01-fintech-banking-trading-payments/11-cross-border-payment-settlement-iso20022-swift.md) | JPMorgan Chase, Goldman Sachs, Stripe | Global Banking Rails |
| 12 | ✅ | [Design a Unified Payments Interface (UPI) / Real-Time P2P Transfer System](01-fintech-banking-trading-payments/12-upi-realtime-p2p-transfer-system.md) | Microsoft, JPMorgan Chase, Amazon, Google | Real-Time Payments |
| 13 | ✅ | [Design a Merchant Payout & Batch Disbursement System](01-fintech-banking-trading-payments/13-merchant-payout-batch-disbursement-system.md) | Stripe, Intuit, Amazon, JPMorgan Chase | FinTech & Payments |
| 14 | ✅ | [Design a High-Scale Tax Filing & Financial Transaction Pipeline (Peak Deadline Traffic)](01-fintech-banking-trading-payments/14-high-scale-tax-filing-financial-transaction-pipeline.md) | Intuit, JPMorgan Chase | FinTech & Tax/Accounting |
| 15 | ✅ | [Design an Immutable Financial Audit Trail & Regulatory Record Retention System](01-fintech-banking-trading-payments/15-immutable-financial-audit-trail-regulatory-retention.md) | JPMorgan Chase, Goldman Sachs, Intuit, Salesforce | Banking Compliance & Audit |
| 16 | ✅ | [Design a Fleet Insurance / Bulk Enterprise Policy Onboarding Platform](01-fintech-banking-trading-payments/16-fleet-insurance-bulk-enterprise-policy-onboarding.md) | JPMorgan Chase, Salesforce | Enterprise FinTech & Insurance |

---

## 2. Data Platforms, Lakehouse, Streaming & Big Data Infrastructure

| # | Status | Problem Statement | Companies | Category |
| :---: | :---: | :--- | :--- | :--- |
| 17 | ✅ | [Design a Distributed ACID Transactional Storage Layer on Object Storage (like Delta Lake)](02-data-platforms-lakehouse-streaming/17-distributed-acid-transactional-storage-delta-lake.md) | Databricks, Amazon, Microsoft, Google | Data Lakehouse & Storage |
| 18 | ✅ | [Design a Global Data Metadata & Fine-Grained Governance Catalog (like Unity Catalog)](02-data-platforms-lakehouse-streaming/18-global-data-metadata-governance-catalog-unity-catalog.md) | Databricks, Salesforce, Microsoft, Google | Data Platform & Governance |
| 19 | ✅ | [Design a High-Throughput Real-Time File Auto-Loader & Streaming Ingestion Engine](02-data-platforms-lakehouse-streaming/19-realtime-file-auto-loader-streaming-ingestion-engine.md) | Databricks, Amazon, Google, Rubrik | Streaming & Data Ingestion |
| 20 | ✅ | [Design a Disaggregated Distributed Shuffle Service for Compute Engines (like Spark)](02-data-platforms-lakehouse-streaming/20-disaggregated-distributed-shuffle-service-spark.md) | Databricks, Google, Amazon, Microsoft | Distributed Compute |
| 21 | ✅ | [Design a Real-Time Change Data Capture (CDC) & Multi-Region Data Sync Pipeline](02-data-platforms-lakehouse-streaming/21-realtime-cdc-multi-region-data-sync-pipeline.md) | Databricks, Goldman Sachs, Amazon, Uber | Data Streaming & Replication |
| 22 | ✅ | [Design a Distributed Machine Learning Feature Store (Online + Offline Serving)](02-data-platforms-lakehouse-streaming/22-distributed-ml-feature-store-online-offline.md) | Databricks, Uber, Netflix, Google, Meta | ML/Data Infrastructure |
| 23 | ✅ | [Design a Real-Time Ad Click Aggregation & Deduplication Analytics Pipeline](02-data-platforms-lakehouse-streaming/23-realtime-ad-click-aggregation-deduplication-pipeline.md) | Google, Meta, Amazon, Apple | Stream Analytics & AdTech |
| 24 | ✅ | [Design a Real-Time Top-K Trending Items / Sales / Gaming Leaderboard System](02-data-platforms-lakehouse-streaming/24-realtime-top-k-trending-leaderboard-system.md) | Microsoft, Google, Amazon, Walmart, Meta | Real-Time Stream Analytics |
| 25 | ✅ | [Design a Scalable Log Tailing, Telemetry & Distributed Monitoring System (like Datadog)](02-data-platforms-lakehouse-streaming/25-scalable-log-tailing-telemetry-monitoring-datadog.md) | Rubrik, Google, Microsoft, Amazon, Databricks | Observability & Telemetry |
| 26 | ✅ | [Design a Real-Time Priority-Based Event Processing & Financial Dashboard System](02-data-platforms-lakehouse-streaming/26-realtime-priority-event-processing-financial-dashboard.md) | Goldman Sachs, JPMorgan Chase, Databricks | Event-Driven Analytics |

---

## 3. Backup, Security, Storage & Core Infrastructure

| # | Status | Problem Statement | Companies | Category |
| :---: | :---: | :--- | :--- | :--- |
| 27 | ✅ | [Design a Terabyte-Scale Fault-Tolerant Distributed File Transfer Tool (Checkpointing & Resume)](03-backup-security-storage-infra/27-terabyte-scale-fault-tolerant-file-transfer-tool.md) | Rubrik, Databricks, Google, Amazon | Data Infrastructure & Backup |
| 28 | ✅ | [Design an Immutable Enterprise Backup, Chunk-Based Deduplication & Rapid Restore System](03-backup-security-storage-infra/28-immutable-enterprise-backup-deduplication-rapid-restore.md) | Rubrik, Amazon, Microsoft, Databricks | Data Security & Backup |
| 29 | ✅ | [Design a Distributed File Integrity & Malware Tamper Detection System (Merkle Trees)](03-backup-security-storage-infra/29-distributed-file-integrity-malware-tamper-detection-merkle.md) | Microsoft, Rubrik, Google, Apple | Cloud Security & Storage |
| 30 | ✅ | [Design a Distributed Task & Worker Cluster Rebalancer (Preventing Hot-Spotting)](03-backup-security-storage-infra/30-distributed-task-worker-cluster-rebalancer.md) | Rubrik, Databricks, Google, Amazon | Cluster Orchestration |
| 31 | ✅ | [Design a Cloud Object Storage Service (like AWS S3)](03-backup-security-storage-infra/31-cloud-object-storage-service-aws-s3.md) | Amazon, Google, Microsoft, Databricks, Rubrik | Cloud Storage Infrastructure |
| 32 | ✅ | [Design a Content Delivery Network (CDN) from Scratch](03-backup-security-storage-infra/32-content-delivery-network-cdn-from-scratch.md) | Amazon, Netflix, Apple, Google, Adobe | Edge & Network Infrastructure |
| 33 | ✅ | [Design a Global Multi-Region Low-Latency Data Synchronization & Active-Active System](03-backup-security-storage-infra/33-global-multi-region-active-active-data-sync.md) | Goldman Sachs, Apple, Google, Amazon, Microsoft | Global Distributed Systems |
| 34 | ✅ | [Design a Zero-Downtime Legacy-to-Cloud Cache or Database Migration Architecture](03-backup-security-storage-infra/34-zero-downtime-legacy-to-cloud-migration.md) | Salesforce, Intuit, JPMorgan Chase, Amazon | Cloud Modernization & Infra |
| 35 | ✅ | [Design a Network / Distributed File System (like GFS / HDFS)](03-backup-security-storage-infra/35-distributed-file-system-gfs-hdfs.md) | Google, Salesforce, Rubrik, Databricks, Microsoft | Distributed Storage |

---

## 4. Multi-Tenant SaaS, Enterprise Platforms & Cloud Workflows

| # | Status | Problem Statement | Companies | Category |
| :---: | :---: | :--- | :--- | :--- |
| 36 | ✅ | [Design a Multi-Tenant CRM Database & Query Routing Engine (Noisy-Neighbor Isolation)](04-multi-tenant-saas-enterprise/36-multi-tenant-crm-database-query-routing-engine.md) | Salesforce, Microsoft, Intuit, Adobe | Multi-Tenant Cloud SaaS |
| 37 | ✅ | [Design a Global Metadata-Driven Application & Dynamic Configuration Service](04-multi-tenant-saas-enterprise/37-global-metadata-driven-app-dynamic-config-service.md) | Salesforce, Intuit, Microsoft, Google | Multi-Tenant Platform |
| 38 | ✅ | [Design a Multi-Tenant Resource Quota & Governor Limits Enforcement Service](04-multi-tenant-saas-enterprise/38-multi-tenant-resource-quota-governor-limits-service.md) | Salesforce, Amazon, Microsoft, Google | Cloud SaaS Governance |
| 39 | ✅ | [Design a Global Data & Record De-Duplication Service for Massive Ingestion Streams](04-multi-tenant-saas-enterprise/39-global-data-record-deduplication-service.md) | Salesforce, Rubrik, Databricks, Amazon | Enterprise Data Platform |
| 40 | ✅ | [Design an Enterprise Software Ordering & Volume Licensing Provisioning Service](04-multi-tenant-saas-enterprise/40-enterprise-software-ordering-volume-licensing-service.md) | Microsoft, Adobe, Salesforce | Enterprise SaaS Commerce |
| 41 | ✅ | [Design a High-Throughput Event Bus & Reliable Webhook Delivery System (like Platform Events)](04-multi-tenant-saas-enterprise/41-high-throughput-event-bus-reliable-webhook-delivery.md) | Salesforce, Stripe, Amazon, Intuit | Event-Driven Integrations |
| 42 | ✅ | [Design an Automated Cross-Organization Chained Workflow / Task Orchestration Engine](04-multi-tenant-saas-enterprise/42-cross-org-chained-workflow-task-orchestration-engine.md) | Intuit, Salesforce, Amazon, Microsoft | Enterprise Workflow Automation |
| 43 | ✅ | [Design an Enterprise Secure Document Management & Search Platform (Upload, Scan, Index)](04-multi-tenant-saas-enterprise/43-enterprise-secure-document-management-search-platform.md) | JPMorgan Chase, Adobe, Microsoft, Google | Enterprise Content Storage |
| 44 | ✅ | [Design a Fine-Grained Role-Based Access Control (RBAC) & Permission Evaluation System](04-multi-tenant-saas-enterprise/44-fine-grained-rbac-permission-evaluation-system.md) | Intuit, Meta, Salesforce, Databricks, Google | Identity & Access Security |

---

## 5. E-Commerce, Retail, Inventory & Logistics

| # | Status | Problem Statement | Companies | Category |
| :---: | :---: | :--- | :--- | :--- |
| 45 | ✅ | [Design a Global Real-Time Omnichannel Inventory Management System (Stores + Warehouses)](05-ecommerce-retail-inventory-logistics/45-global-realtime-omnichannel-inventory-management.md) | Walmart, Amazon, Apple | Retail & Supply Chain |
| 46 | ✅ | [Design an E-Commerce Flash Sale & High-Concurrency Checkout System (Black Friday Scale)](05-ecommerce-retail-inventory-logistics/46-ecommerce-flash-sale-high-concurrency-checkout.md) | Walmart, Amazon, Intuit, Microsoft | High-Concurrency E-Commerce |
| 47 | ✅ | [Design an Omnichannel Order Fulfillment & Dynamic Routing System (Pickup vs. Ship)](05-ecommerce-retail-inventory-logistics/47-omnichannel-order-fulfillment-dynamic-routing.md) | Walmart, Amazon | Retail Logistics & Fulfillment |
| 48 | ✅ | [Design a Large-Scale E-Commerce Product Catalog, Search & Ranking System](05-ecommerce-retail-inventory-logistics/48-ecommerce-product-catalog-search-ranking-system.md) | Walmart, Amazon, Google, Apple | E-Commerce Search & Discovery |
| 49 | ✅ | [Design a Real-Time Dynamic Pricing Engine (Demand, Inventory & Competitor Signals)](05-ecommerce-retail-inventory-logistics/49-realtime-dynamic-pricing-engine.md) | Walmart, Amazon, Uber | Retail & Marketplace Pricing |
| 50 | ✅ | [Design an E-Commerce Past Order History & Search Service (CQRS Architecture)](05-ecommerce-retail-inventory-logistics/50-ecommerce-past-order-history-search-cqrs.md) | Walmart, Amazon | E-Commerce Data Access |
| 51 | ✅ | [Design an Amazon Locker Allocation, Drop-Off & Pickup Management System](05-ecommerce-retail-inventory-logistics/51-amazon-locker-allocation-dropoff-pickup-system.md) | Amazon, Walmart | Physical-Digital Logistics |
| 52 | ✅ | [Design a Real-Time Package Delivery Tracking & Proof-of-Delivery Workflow](05-ecommerce-retail-inventory-logistics/52-realtime-package-delivery-tracking-proof-of-delivery.md) | Amazon, Walmart, Uber | Supply Chain & Tracking |
| 53 | ✅ | [Design a High-Concurrency Event/Movie Ticket Booking System (like Ticketmaster / BookMyShow)](05-ecommerce-retail-inventory-logistics/53-high-concurrency-event-movie-ticket-booking-system.md) | Apple, Salesforce, Walmart, Adobe, Amazon | Concurrency & Reservations |
| 54 | ✅ | [Design a High-Concurrency Limited-Inventory Voucher / "First N Users Free" Allocation System](05-ecommerce-retail-inventory-logistics/54-limited-inventory-voucher-first-n-users-allocation.md) | Intuit, Walmart, Amazon, Goldman Sachs | Concurrency & Locking |

---

## 6. Real-Time Collaboration, Creative Assets & Media Streaming

| # | Status | Problem Statement | Companies | Category |
| :---: | :---: | :--- | :--- | :--- |
| 55 | ✅ | [Design a Real-Time Collaborative Document or Vector Editor (like Google Docs / Figma / Adobe Express)](06-realtime-collaboration-media-streaming/55-realtime-collaborative-document-vector-editor.md) | Adobe, Google, Microsoft, Amazon | Real-Time Collaboration (OT/CRDT) |
| 56 | ✅ | [Design a Cloud Storage & Multi-Device Sync Engine with Conflict Resolution (like iCloud / Google Drive)](06-realtime-collaboration-media-streaming/56-cloud-storage-multi-device-sync-engine.md) | Apple, Google, Adobe, Microsoft, Amazon | Cloud Storage & Device Sync |
| 57 | ✅ | [Design a Large-Scale Digital Asset Management (DAM) & Media Preview Pipeline (Creative Cloud)](06-realtime-collaboration-media-streaming/57-large-scale-digital-asset-management-dam-pipeline.md) | Adobe, Apple, Meta, Google | Rich Media & Binary Pipelines |
| 58 | ✅ | [Design a Global Video Streaming Platform (like YouTube / Netflix / Prime Video)](06-realtime-collaboration-media-streaming/58-global-video-streaming-platform-youtube-netflix.md) | Google, Netflix, Amazon, Apple, Meta | Media Streaming & CDN |
| 59 | ✅ | [Design a Distributed Asynchronous Video Transcoding & Rendering Pipeline](06-realtime-collaboration-media-streaming/59-distributed-async-video-transcoding-rendering-pipeline.md) | Netflix, Adobe, Google, Amazon, Meta | Media Compute Pipelines |
| 60 | ✅ | [Design a Music & Podcast Streaming Infrastructure with Offline Downloads (like Apple Music / Spotify)](06-realtime-collaboration-media-streaming/60-music-podcast-streaming-offline-downloads.md) | Apple, Amazon, Google | Audio Streaming & Edge Caching |
| 61 | ✅ | [Design a Multi-Tier Licensed Live Webinar & Interactive Streaming Platform (like Twitch / Zoom)](06-realtime-collaboration-media-streaming/61-multi-tier-licensed-live-webinar-streaming-platform.md) | Adobe, Amazon, Microsoft, Apple | Live Streaming & Licensing |
| 62 | ✅ | [Design a Photo & Short-Video Sharing Platform (like Instagram / Reels)](06-realtime-collaboration-media-streaming/62-photo-short-video-sharing-platform-instagram-reels.md) | Meta, Intuit, Google, Apple | Consumer Media & Social |

---

## 7. Messaging, Social Feeds, Search & Geospatial Systems

| # | Status | Problem Statement | Companies | Category |
| :---: | :---: | :--- | :--- | :--- |
| 63 | ✅ | [Design a Real-Time Distributed Chat & Messaging System (like WhatsApp / iMessage / Teams)](07-messaging-social-search-geospatial/63-realtime-distributed-chat-messaging-whatsapp-teams.md) | Apple, Microsoft, Meta, Google, Amazon | Real-Time Messaging |
| 64 | ✅ | [Design a Social Media News Feed & Timeline Generation System (like X / Twitter / Facebook)](07-messaging-social-search-geospatial/64-social-media-news-feed-timeline-generation.md) | Meta, Goldman Sachs, Google, Amazon | Social Graph & Fan-Out |
| 65 | ✅ | [Design a Real-Time News Aggregation & Personalization Feed (like Google News)](07-messaging-social-search-geospatial/65-realtime-news-aggregation-personalization-feed.md) | Google, Apple, Meta | Content Aggregation & Feeds |
| 66 | ✅ | [Design a Web-Scale Search Engine (Distributed Web Crawler, Inverted Index & Ranking)](07-messaging-social-search-geospatial/66-web-scale-search-engine-crawler-inverted-index.md) | Google, Microsoft, Amazon | Search Infrastructure |
| 67 | ✅ | [Design a Global Low-Latency Typeahead / Search Autocomplete Service](07-messaging-social-search-geospatial/67-global-low-latency-typeahead-search-autocomplete.md) | Google, Adobe, Amazon, Walmart, Microsoft | Search & Edge Caching |
| 68 | ✅ | [Design a Ride-Sharing Dispatch & Real-Time Location Tracking Service (like Uber)](07-messaging-social-search-geospatial/68-ride-sharing-dispatch-realtime-location-tracking-uber.md) | Uber, Google, Amazon, Meta | Geospatial & Real-Time Matching |
| 69 | ✅ | [Design a Multi-Party Food Delivery Marketplace & ETA Prediction System (like UberEats)](07-messaging-social-search-geospatial/69-multi-party-food-delivery-marketplace-eta-prediction.md) | Uber, Amazon, Salesforce, Walmart | Logistics & Matching |
| 70 | ✅ | [Design a Global Navigation, Maps & Real-Time Traffic Routing Service (like Google / Apple Maps)](07-messaging-social-search-geospatial/70-global-navigation-maps-realtime-traffic-routing.md) | Google, Apple, Uber | Geospatial & Graph Routing |
| 71 | ✅ | [Design a Proximity & Location-Based Discovery Service (like Yelp / Tinder / Find My)](07-messaging-social-search-geospatial/71-proximity-location-based-discovery-yelp-find-my.md) | Apple, Salesforce, Uber, Google | Geospatial Indexing |
| 72 | ✅ | [Design a Real-Time Surge Pricing Engine Using Sliding Window Streams](07-messaging-social-search-geospatial/72-realtime-surge-pricing-engine-sliding-window.md) | Uber, Walmart, Amazon | Streaming & Pricing |
| 73 | ✅ | [Design a Distributed Social Graph & Degree-of-Separation Traversal Service (like LinkedIn)](07-messaging-social-search-geospatial/73-distributed-social-graph-degree-of-separation-linkedin.md) | Microsoft, Rubrik, Meta, Google | Graph Systems |

---

## 8. Core Distributed Systems Building Blocks

| # | Status | Problem Statement | Companies | Category |
| :---: | :---: | :--- | :--- | :--- |
| 74 | ✅ | [Design a Distributed Rate Limiter & API Gateway (with Priority/VIP Tiers & Multi-Region Sync)](08-core-distributed-systems/74-distributed-rate-limiter-api-gateway-multi-region.md) | Apple, Intuit, Adobe, Salesforce, Google, Amazon, Netflix | Core Infrastructure |
| 75 | ✅ | [Design a Distributed Task / Delayed Job / Cron Scheduler (At-Least-Once & Exactly-Once)](08-core-distributed-systems/75-distributed-task-delayed-job-cron-scheduler.md) | Salesforce, Microsoft, Rubrik, Google, Amazon | Distributed Orchestration |
| 76 | ✅ | [Design a Distributed Message Queue / Pub-Sub Broker (like Apache Kafka / AWS SQS)](08-core-distributed-systems/76-distributed-message-queue-pub-sub-kafka-sqs.md) | Rubrik, Amazon, Salesforce, Goldman Sachs, Microsoft, Google | Messaging Infrastructure |
| 77 | ✅ | [Design a Multi-Channel Distributed Notification & Alerting System (Push/SMS/Email/APNs)](08-core-distributed-systems/77-multi-channel-distributed-notification-alerting-system.md) | Walmart, Intuit, Salesforce, Apple, Amazon, JPMorgan Chase | Notification Platform |
| 78 | ✅ | [Design a Distributed Key-Value Store (like DynamoDB / Cassandra)](08-core-distributed-systems/78-distributed-key-value-store-dynamodb-cassandra.md) | Amazon, Apple, Google, Databricks, Microsoft | Distributed Databases |
| 79 | ✅ | [Design a Distributed In-Memory Caching Layer (like Redis / Memcached)](08-core-distributed-systems/79-distributed-in-memory-caching-layer-redis-memcached.md) | Apple, Goldman Sachs, Netflix, Salesforce, Amazon, Google | Caching Infrastructure |
| 80 | ✅ | [Design a Globally Distributed Strongly Consistent Database (like Google Spanner)](08-core-distributed-systems/80-globally-distributed-strongly-consistent-db-spanner.md) | Google, Microsoft, Amazon, Goldman Sachs | Distributed Databases |
| 81 | ✅ | [Design a Distributed Unique ID Generator (like Snowflake IDs)](08-core-distributed-systems/81-distributed-unique-id-generator-snowflake.md) | Goldman Sachs, JPMorgan Chase, Amazon, Google, Meta | Distributed Primitives |
| 82 | ✅ | [Design a Distributed Lock Manager & Coordination Service (like ZooKeeper / etcd)](08-core-distributed-systems/82-distributed-lock-manager-coordination-zookeeper-etcd.md) | Rubrik, Databricks, Google, Amazon, Salesforce | Distributed Consensus |
| 83 | ✅ | [Design a Scalable URL Shortener / Pastebin Service](08-core-distributed-systems/83-scalable-url-shortener-pastebin-service.md) | Intuit, Amazon, Google, Microsoft, Adobe | Classic Web Scale |

---

## 9. Modern AI, LLM, RAG & Agentic Systems (2025–2026)

| # | Status | Problem Statement | Companies | Category |
| :---: | :---: | :--- | :--- | :--- |
| 84 | ✅ | [Design a Production ChatGPT / Enterprise LLM Q&A Platform (Streaming, Context & Rate Limits)](09-ai-llm-rag-agentic-systems/84-production-chatgpt-enterprise-llm-qa-platform.md) | Google, Microsoft, Amazon, Meta, Apple | GenAI & LLM Serving |
| 85 | ✅ | [Design a Permission-Aware Enterprise RAG Knowledge Search System (Hybrid Vector + BM25)](09-ai-llm-rag-agentic-systems/85-permission-aware-enterprise-rag-knowledge-search.md) | Microsoft, Meta, Google, Salesforce, Databricks | Enterprise RAG & Search |
| 86 | ✅ | [Design an AI-Powered Financial Advisory & Classification API (Privacy, Hallucination Guardrails)](09-ai-llm-rag-agentic-systems/86-ai-financial-advisory-classification-api-guardrails.md) | Intuit, JPMorgan Chase, Goldman Sachs | FinTech AI & Guardrails |
| 87 | ✅ | [Design an Autonomous Agentic Customer Support & Refunds Orchestration System](09-ai-llm-rag-agentic-systems/87-autonomous-agentic-customer-support-refunds-orchestration.md) | Amazon, Salesforce, Intuit, Microsoft | Agentic AI & Workflows |
| 88 | ✅ | [Design a Hybrid On-Device + Cloud Voice/AI Assistant (like Siri / Apple Intelligence)](09-ai-llm-rag-agentic-systems/88-hybrid-on-device-cloud-voice-ai-assistant-siri.md) | Apple, Google, Amazon | Edge-Cloud Privacy AI |
| 89 | ✅ | [Design a Real-Time Multimodal Voice, Video & Screen-Context AI Assistant](09-ai-llm-rag-agentic-systems/89-realtime-multimodal-voice-video-screen-ai-assistant.md) | Google, Microsoft, Meta, Apple | Multimodal AI Systems |
| 90 | ✅ | [Design a Generative AI Image/Media Rendering & Caching Pipeline (like Adobe Firefly)](09-ai-llm-rag-agentic-systems/90-generative-ai-image-media-rendering-caching-firefly.md) | Adobe, Meta, Google, Apple | GenAI Media Infrastructure |
| 91 | ✅ | [Design an LLM Inference Serving & Continuous Batching System (TTFT, KV Cache & Model Router)](09-ai-llm-rag-agentic-systems/91-llm-inference-serving-continuous-batching-kv-cache.md) | Google, Meta, Amazon, Microsoft, Databricks | AI Inference Infrastructure |
| 92 | ✅ | [Design a Large-Scale Offline Batch ML Inference Pipeline with Progress-Aware Retries](09-ai-llm-rag-agentic-systems/92-large-scale-offline-batch-ml-inference-pipeline.md) | Google, Databricks, Amazon, Meta | ML Batch Infrastructure |
| 93 | ✅ | [Design a Multi-Tenant Enterprise Copilot for Long-Document Analysis & Grounded Citations](09-ai-llm-rag-agentic-systems/93-multi-tenant-enterprise-copilot-long-document-citations.md) | Microsoft, Adobe, Salesforce, Intuit | Enterprise GenAI |
| 94 | ✅ | [Design a Personalized Recommendation Engine (Candidate Generation, Ranking & Serving)](09-ai-llm-rag-agentic-systems/94-personalized-recommendation-engine-candidate-ranking.md) | Amazon, Netflix, Google, Meta, Walmart | ML Recommendations |
| 95 | ✅ | [Design an AI Content Moderation & Multi-Modal Document Classification Pipeline](09-ai-llm-rag-agentic-systems/95-ai-content-moderation-multimodal-classification-pipeline.md) | Meta, Google, Amazon, Adobe, Intuit | Trust, Safety & AI Pipelines |

---

## 10. High-Frequency Low-Level Design (LLD) & Concurrency Systems

| # | Status | Problem Statement | Companies | Category |
| :---: | :---: | :--- | :--- | :--- |
| 96 | ✅ | [Design a Concurrent Dependency-Graph Job Scheduler (Thread Pools & Topological Execution)](10-lld-and-concurrency/96-concurrent-dependency-graph-job-scheduler-lld.md) | Rubrik, Adobe, Salesforce, Goldman Sachs | Concurrency & LLD |
| 97 | ✅ | [Design a Thread-Safe In-Memory LRU / LFU Cache with TTL & Eviction Policies](10-lld-and-concurrency/97-thread-safe-in-memory-lru-lfu-cache-ttl-lld.md) | Goldman Sachs, Adobe, Salesforce, Walmart, Apple, Databricks | Concurrency & LLD |
| 98 | ✅ | [Design a Thread-Safe Bounded Blocking Queue & Custom Reader-Writer Lock from Scratch](10-lld-and-concurrency/98-thread-safe-bounded-blocking-queue-rw-lock-lld.md) | Rubrik, Goldman Sachs, Salesforce, Adobe | Systems Coding & Concurrency |
| 99 | ✅ | [Design a Multi-Level Parking Lot / Contiguous Resource Allocation System](10-lld-and-concurrency/99-multi-level-parking-lot-contiguous-resource-allocation-lld.md) | Microsoft, Walmart, Adobe, Amazon, Rubrik | OOD & Concurrency LLD |
| 100 | ✅ | [Design a Shopping Cart, Checkout & Inventory Locking Engine (Optimistic vs. Pessimistic)](10-lld-and-concurrency/100-shopping-cart-checkout-inventory-locking-engine-lld.md) | Microsoft, Walmart, Amazon, Adobe | E-Commerce LLD |
| 101 | ✅ | [Design an Extensible Multi-Provider Notification Service Framework (Fallback & Retries)](10-lld-and-concurrency/101-extensible-multi-provider-notification-framework-lld.md) | Walmart, Salesforce, JPMorgan Chase | Design Patterns & LLD |
| 102 | ✅ | [Design a Splitwise / Multi-Tenant Expense Sharing & Settlement Service](10-lld-and-concurrency/102-splitwise-multi-tenant-expense-sharing-settlement-lld.md) | Adobe, Amazon, Intuit, JPMorgan Chase | FinTech OOD & LLD |
| 103 | ✅ | [Design a Concurrent Elevator Control System](10-lld-and-concurrency/103-concurrent-elevator-control-system-lld.md) | Apple, Amazon, Microsoft, Goldman Sachs | State Machine & LLD |
| 104 | ✅ | [Design a Sliding-Window Rate Limiter / Log Metrics Aggregator Data Structure](10-lld-and-concurrency/104-sliding-window-rate-limiter-log-metrics-aggregator-lld.md) | Goldman Sachs, Databricks, Rubrik, Apple | Systems Coding & LLD |
| 105 | ✅ | [Design a Delivery Partner Matching & Order State Machine Service](10-lld-and-concurrency/105-delivery-partner-matching-order-state-machine-lld.md) | JPMorgan Chase, Salesforce, Amazon, Uber | Backend OOD & LLD |
