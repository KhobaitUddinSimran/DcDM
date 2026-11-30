# Deepfake Call Detector (DcDM)

An Android/Kotlin prototype that captures microphone audio for a live deepfake-detection demo. The app contains a client for sending audio to a configurable Hugging Face Gradio service, but the repository does not include that service or its model weights, and the checked-in endpoint is still a placeholder.

## Overview

The main implemented detection flow is manually started from the Live Detection screen. It reads short PCM microphone buffers, wraps each buffer as a temporary WAV file, and attempts to submit it to a remote prediction API. When repeated API requests fail, the application falls back to a randomized demo result. That fallback is not model inference and must not be interpreted as a real classification.

No accuracy or evaluation metrics are claimed: there is no benchmark report or reproducible evaluation in this repository.

## Tech Stack

- Kotlin 1.9.0, Android Gradle Plugin 8.6.0, Gradle 8.7, Android SDK compile 35 (minimum SDK 26).
- Jetpack Compose and Navigation Compose for the Android UI.
- Kotlin coroutines and `StateFlow` for background work and UI state.
- Retrofit, OkHttp, and Gson for the Hugging Face Gradio API client.
- Firebase Authentication, Firestore, and Analytics dependencies; call-history code uses Firebase Auth and Firestore.
- TensorFlow Lite libraries are declared as dependencies, but no model asset or TensorFlow Lite inference call was found in the app source. The implemented API path is remote, not on-device inference.

## Architecture

- `MainActivity.kt` hosts the Compose navigation flow, including `LiveDetectionScreen`.
- `ui/viewmodel/LiveDetectionViewModel.kt` captures microphone input with Android `AudioRecord`, groups it into short windows, and calls `DeepfakeDetectionRepository`.
- `api/DeepfakeDetectionRepository.kt` creates a temporary WAV and delegates prediction requests to `HuggingFaceApiClient`.
- `api/HuggingFaceApiClient.kt` and `HuggingFaceApiService.kt` implement the intended Gradio upload and prediction calls. The default Space URL is a placeholder, and the remote service is not part of this repository.
- `data/CallHistoryRepository.kt` reads and writes user call-history records in Firestore.
- `detection/LiveDetectionManager.kt` and `audio/AudioRecorder.kt` provide additional microphone capture paths. A call-state receiver and foreground recording service also exist, but see the limitations below.

## Setup

1. Install Android Studio with JDK 17 and Android SDK Platform 35.
2. Clone and open the project:

   ```sh
   git clone https://github.com/KhobaitUddinSimran/DcDM.git
   cd DcDM
   ```

3. Configure Firebase for the app and place the generated `google-services.json` in `app/`. This file is intentionally ignored and is not included in the repository.
4. Android Studio creates/maintains the root `local.properties` with the local SDK path. To configure the intended Hugging Face endpoint, add `HF_SPACE_URL=https://<your-space-host>.hf.space/` there. Do not commit this local configuration.
5. Open the project in Android Studio and sync Gradle, or build from the repository root:

   ```sh
   ./gradlew :app:assembleDebug
   ```

   The remote endpoint setting is not currently initialized by the manifest: `DeepfakeCallDetectorApp` is not declared as the application class. Configure that wiring before expecting the URL setting to take effect.

## Scope & Limitations

- The default Hugging Face URL is a placeholder. No deployed endpoint, server implementation, model weights, or measured model performance is included here.
- After repeated API failures, `DeepfakeDetectionRepository` returns a randomized demo label and confidence. Demo output is not evidence that the audio was classified correctly.
- No packaged sample audio or `sampleAudioList.kt` file is present in the inspected source tree, and no on-device TensorFlow Lite model is included.
- The user-started Live Detection flow listens to the device microphone; it is not proof of direct access to both sides of cellular call audio. Although call-state/recording components exist, the manifest names `.CallReceive` while the Kotlin receiver class is `CallReceiver`, so automatic call-state recording is not correctly wired as checked in.
- `DeepfakeCallDetectorApp` is not registered in `AndroidManifest.xml`, so its Hugging Face URL initialization is not run by the current app configuration.
- Audio sent to a configured external inference service leaves the device. Firebase call-history behavior also requires a configured Firebase project. Treat this as an experimental prototype, not a validated or production-ready call-protection tool.
