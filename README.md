# Guardian Sentinels 🛡️
### Privacy-First Hybrid Edge-Cloud Child Safety Agent

Guardian Sentinels is a next-generation safety system designed for the **Google Gemini 3 Hackathon**. It uses a hybrid approach: local AI on the device for real-time monitoring and **Gemini 3** for deep context-aware reasoning.

## 📂 Repository Structure

- **`/GuardianSentinels`**: The Android application (Kotlin). It performs on-device monitoring, local filtering, and communicates with Gemini 3 for risk analysis.
- **`/web`**: The Parent Dashboard (HTML/JS/Firebase). It allows parents to monitor safety alerts, keywords, and interact with the Gemini 3 Commander for interventions.

---

## 🚀 Setup & Configuration

### 1. Android Application (`/GuardianSentinels`)

To run the Android application, you need to configure the following:

- **Firebase**: 
  - Create a Firebase project at [Firebase Console](https://console.firebase.google.com/).
  - Add an Android app to your project and download the `google-services.json` file.
  - Place `google-services.json` inside the `GuardianSentinels/app/` directory.
- **Gemini API Key**:
  - Obtain an API key from [Google AI Studio](https://aistudio.google.com/).
  - Add your key to `GuardianSentinels/gradle.properties`:
    ```properties
    GEMINI_API_KEY=your_actual_api_key_here
    ```
- **Local Properties**:
  - Ensure the Android SDK path is correctly set in `GuardianSentinels/local.properties`.

### 2. Web Dashboard (`/web`)

The web dashboard is a static site integrated with Firebase.

- **Firebase Configuration**:
  - Open `web/public/js/modules.js`.
  - Replace the placeholders in `firebaseConfig` with your Firebase project credentials.
- **Gemini API Key**:
  - In the same `web/public/js/modules.js` file, replace `YOUR_GEMINI_API_KEY` with your actual key.
- **Deployment**:
  - You can use **Firebase Hosting** to deploy the dashboard:
    ```bash
    cd web
    firebase deploy
    ```

---

## 🏛️ Key Features

- **Edge Monitoring**: Continuous screen and accessibility analysis to detect potential risks locally.
- **Gemini 3 Pulse**: Real-time cloud reasoning that distinguishes between safe activities and actual threats.
- **Actionable Interventions**: The Gemini Commander suggests and executes commands (like locking devices or sending warnings) based on detected risks.
- **Privacy-First**: Sensitive data is processed locally; only potential risks are sent to the cloud for analysis.

## 🏆 Hackathon Tracks
Targeting **The Marathon Agent** and **Social Good** tracks.
