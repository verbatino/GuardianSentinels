# Guardian Sentinels 🛡️
### Gemini 3 Hackathon Entry - "Action Era" Track

**Guardian Sentinels** is a privacy-first, hybrid Edge-Cloud child safety agent. It runs autonomously on the child's device to detect risks in real-time using local AI, and leverages **Gemini 3** for context-aware reasoning only when necessary.

## 🏗️ Architecture
- **Edge Layer (Android + ExecuTorch)**: 
  - `ScreenCaptureService`: Continuous screen monitoring.
  - `AccessibilityMonitorService`: Text content analysis from chat apps.
  - `LocalInferenceManager`: Runs a lightweight model (e.g., MobileNet) on-device to filter "noise" (safe content).
- **Cloud Layer (Gemini 3)**:
  - `CloudReasoningManager`: Analyzes potential risks flagged by the Edge layer.
  - Understands context (e.g., distinguishing between a history lesson and violent content).
- **UI**:
  - `Parent Dashboard`: Real-time feed of safety alerts and AI verdicts.

## 🚀 Getting Started

### Prerequisites
1.  **Android Studio** Hedgehog or later.
2.  **ExecuTorch Model**: 
    - You need to add a quantized `.pte` model (e.g., `mobilenet_v3.pte`) to `app/src/main/assets/`.
    - [ExecuTorch Export Guide](https://pytorch.org/executorch/stable/tutorials/export-to-executorch-tutorial.html)
3.  **Gemini API Key**:
    - Get your key from [Google AI Studio](https://aistudio.google.com/).
    - Open `local.properties` in the project root (create it if missing) and add:
      ```properties
      GEMINI_API_KEY=your_actual_api_key_here
      ```
    - Sync Gradle project. 
    - **Note**: `local.properties` is ignored by git, keeping your key safe.

### Permissions
The app uses sensitive permissions that must be granted manually or through system dialogs:
- **Display over other apps** (for MediaProjection).
- **Accessibility Service** (enable in Android Settings -> Accessibility -> Guardian Sentinels).

## 📂 Project Structure
- `planning/`: Contains `task.md` and `implementation_plan.md`.
- `app/src/main/java/.../service`: Background services (Screen/Accessibility).
- `app/src/main/java/.../ai`: AI Logic (ExecuTorch & Gemini).
- `app/src/main/java/.../ui`: Dashboard and Visualization.

## 🏆 Hackathon Tracks
Targeting **The Marathon Agent** and **Social Good**.
