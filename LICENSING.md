# Licensing

**License:** Business Source License 1.1 (BSL-1.1)  
**Copyright:** Copyright (c) 2026 David Ashe  
**Repository owner:** CoreLink-tech  
**SPDX-License-Identifier:** BSL-1.1

Full text: [LICENSE](LICENSE).

## Ownership

David Ashe retains ownership of the original Hydra.AI source code and documentation.
Publication under BSL-1.1 does **not** transfer ownership and does **not** prevent a
separate non-exclusive commercial or data-licensing agreement.

## Summary (non-binding)

- Non-production use, modification, and redistribution under BSL-1.1 are allowed as stated in LICENSE.
- Production use of a competing commercial product substantially similar to Hydra.AI requires a separate commercial license.
- Four years after publication of a given version, that version becomes available under Apache License 2.0 (Change License).

## Model weights are licensed separately from this code

The app's BSL-1.1 licence covers Hydra's own code and documentation. Downloaded model files carry
their own licences, which travel with the file and are shown in the model picker before download.

| Model | Licence | Commercial use |
|-------|---------|----------------|
| Qwen3.5 0.8B / 2B / 4B | Apache 2.0 | Permitted |
| Qwen2.5-Coder 0.5B / 1.5B / 7B Instruct | Apache 2.0 | Permitted |
| SmolLM3 3B | Apache 2.0 | Permitted |
| Phi-3.5 Mini Instruct | MIT | Permitted |
| LFM2.5 1.2B Instruct | LFM Open License v1.0 | **Conditional — see below** |

### LFM Open License v1.0 revenue condition

Section 5 ("Commercial Use Limitation") grants commercial rights only while the using entity does
**not** exceed the Threshold, defined as **annual revenue of US$10,000,000 or more**. Commercial use
by an entity at or above that threshold is *not* licensed by the agreement and needs a separate
licence from Liquid AI. The threshold does not apply to a qualified non-profit's non-commercial or
research use.

Practical consequence for Hydra: shipping LFM2.5 is fine below the threshold today, and the model
detail screen states the condition before the download starts. If the business crosses US$10M in
annual revenue, either obtain a commercial licence from Liquid AI or replace Hydra Fast 3 with a
permissively licensed model. This is a scaling constraint, not a prohibition.

Redistribution of LFM weights also requires passing on the licence text and any NOTICE file, per
section 4 of that licence.

## Commercial / data-collaboration inquiries

Contact the repository owner via GitHub (CoreLink-tech).

This summary does not replace the LICENSE file.
