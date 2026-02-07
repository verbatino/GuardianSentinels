
// --- logger.js (HUD Mode) ---
export const GSLogger = {
    log: (msg) => {
        const logger = document.getElementById('gs-logger');
        if (!logger) return;
        const line = document.createElement('div');
        line.className = 'log-line';
        const now = new Date();
        const time = `${now.getHours().toString().padStart(2, '0')}:${now.getMinutes().toString().padStart(2, '0')}:${now.getSeconds().toString().padStart(2, '0')}`;
        line.innerHTML = `<span style="color:#888">[${time}]</span> ${msg}`;
        logger.prepend(line);
    }
};

// --- firebase-config.js ---
import { initializeApp } from "https://www.gstatic.com/firebasejs/9.22.0/firebase-app.js";
import { getFirestore } from "https://www.gstatic.com/firebasejs/9.22.0/firebase-firestore.js";
import { getAuth } from "https://www.gstatic.com/firebasejs/9.22.0/firebase-auth.js";

const firebaseConfig = {
    apiKey: "YOUR_FIREBASE_API_KEY", authDomain: "your-project.firebaseapp.com",
    projectId: "your-project", storageBucket: "your-project.firebasestorage.app",
    messagingSenderId: "YOUR_SENDER_ID", appId: "YOUR_APP_ID"
};

const app = initializeApp(firebaseConfig);
export const db = getFirestore(app);
export const auth = getAuth(app);

// --- AIService ---
import { GoogleGenerativeAI } from "https://esm.run/@google/generative-ai";
const GEMINI_KEY = "YOUR_GEMINI_API_KEY";
const genAI = new GoogleGenerativeAI(GEMINI_KEY);
const model = genAI.getGenerativeModel({ model: "gemini-3-flash-preview" });

export const AIService = {
    evaluateAction: async (content) => {
        GSLogger.log("Gemini 3 Strategy: Assessing tools...");
        const safetyTools = {
            functionDeclarations: [
                { name: "lock_child_device", description: "Lock device.", parameters: { type: "OBJECT", properties: { reason: { type: "string" }, duration_minutes: { type: "number" } }, required: ["reason", "duration_minutes"] } },
                { name: "send_enforcement_warning", description: "Send alert.", parameters: { type: "OBJECT", properties: { message: { type: "string" } }, required: ["message"] } }
            ]
        };
        const toolModel = genAI.getGenerativeModel({ model: "gemini-3-flash-preview", tools: [{ functionDeclarations: safetyTools.functionDeclarations }] });
        try {
            const result = await toolModel.generateContent(`Based on this activity: "${content}", what is the most appropriate safety intervention?`);
            return result.response.functionCalls()?.[0] || { name: 'none' };
        } catch (e) { return null; }
    },
    investigate: async (topic) => {
        try {
            const result = await model.generateContent(`Check safety risks of: "${topic}"`);
            return result.response.text();
        } catch (e) { return "Investigation failed."; }
    }
};

// --- Global Config ---
export const AppConfig = {
    profiles: [
        { id: 'kuba', name: 'Kuba', role: 'Primary Device', avatar: 'K' },
        { id: 'ania', name: 'Ania', role: 'Secondary', avatar: 'A' }
    ]
};

// --- data-service.js ---
import { collection, onSnapshot, query, orderBy, limit, doc, where, deleteDoc, addDoc, serverTimestamp, updateDoc, getDocs } from "https://www.gstatic.com/firebasejs/9.22.0/firebase-firestore.js";

export const DataService = {
    listeners: { reports: null, status: null, devices: null },
    stopReports: () => {
        if (DataService.listeners.reports) {
            DataService.listeners.reports();
            DataService.listeners.reports = null;
        }
    },

    subscribeReports: (uid, callback) => {
        DataService.stopReports();
        GSLogger.log(`Sentinel: Listening for [${uid.substring(0, 8)}...]`);

        // 1. Check dynamic per-user summaries (Ideal)
        const qNew = query(collection(db, `users/${uid}/summaries`), orderBy("timestamp", "desc"), limit(40));
        DataService.listeners.reports = onSnapshot(qNew, (sn) => {
            if (!sn.empty) {
                const data = sn.docs.map(d => ({ id: d.id, ...d.data() }));
                callback(data);
            } else {
                // 2. Fallback to legacy global reports but FILTER BY UID to prevent crosstalk
                GSLogger.log("Sentinel: Recovering historical data from legacy stream...");
                const qLegacy = query(
                    collection(db, "reports"),
                    where("userId", "==", uid),
                    orderBy("timestamp", "desc"),
                    limit(40)
                );
                // Note: If 'userId' index is missing in Firestore this might fail silently. 
                // We'll catch it and try unfiltered if absolutely necessary for hackathon flow.
                onSnapshot(qLegacy, (snLeg) => {
                    const data = snLeg.docs.map(d => ({ id: d.id, ...d.data() }));
                    callback(data);
                }, (err) => {
                    GSLogger.log(`Sync Error: Legacy tunnel restricted. Please link device ${uid.substring(0, 4)}...`);
                });
            }
        });
    },

    subscribeStatus: (callback) => {
        DataService.listeners.status = onSnapshot(doc(db, "status", "connected_device"), (sn) => {
            callback(sn.data());
        });
    },

    deleteReport: async (reportId, uid) => {
        try {
            await deleteDoc(doc(db, `users/${uid}/summaries`, reportId));
            GSLogger.log(`Report ${reportId.substring(0, 8)}... deleted successfully.`);
            return true;
        } catch (e) {
            GSLogger.log(`Error deleting report: ${e.message}`);
            return false;
        }
    },

    subscribeDevices: (callback) => {
        const q = query(collection(db, "devices"), orderBy("last_seen", "desc"));
        DataService.listeners.devices = onSnapshot(q, (sn) => {
            const devices = sn.docs.map(d => ({ uid: d.id, ...d.data() }));
            callback(devices);
        });
    }
};

// --- keyword-service.js ---
import { arrayUnion, arrayRemove, setDoc } from "https://www.gstatic.com/firebasejs/9.22.0/firebase-firestore.js";

export const KeywordService = {
    async getKeywords() {
        try {
            const docRef = doc(db, "config", "global");
            const snapshot = await getDocs(query(collection(db, "config")));
            const globalDoc = snapshot.docs.find(d => d.id === "global");
            if (globalDoc && globalDoc.exists()) {
                return globalDoc.data().risky_keywords || [];
            }
            return [];
        } catch (e) {
            GSLogger.log(`Error fetching keywords: ${e.message}`);
            return [];
        }
    },

    async addKeyword(keyword) {
        try {
            const docRef = doc(db, "config", "global");
            await updateDoc(docRef, {
                risky_keywords: arrayUnion(keyword.toLowerCase())
            });
            GSLogger.log(`Keyword "${keyword}" added to global config.`);
            return true;
        } catch (e) {
            // If document doesn't exist, create it
            try {
                await setDoc(docRef, { risky_keywords: [keyword.toLowerCase()] }, { merge: true });
                GSLogger.log(`Keyword "${keyword}" added to global config.`);
                return true;
            } catch (e2) {
                GSLogger.log(`Error adding keyword: ${e2.message}`);
                return false;
            }
        }
    },

    async removeKeyword(keyword) {
        try {
            const docRef = doc(db, "config", "global");
            await updateDoc(docRef, {
                risky_keywords: arrayRemove(keyword.toLowerCase())
            });
            GSLogger.log(`Keyword "${keyword}" removed from global config.`);
            return true;
        } catch (e) {
            GSLogger.log(`Error removing keyword: ${e.message}`);
            return false;
        }
    },

    subscribeKeywords(callback) {
        return onSnapshot(doc(db, "config", "global"), (sn) => {
            if (sn.exists()) {
                callback(sn.data().risky_keywords || []);
            }
        });
    }
};

// --- device-service.js ---
export const DeviceService = {
    async updateDeviceName(uid, name) {
        try {
            await updateDoc(doc(db, "devices", uid), { device_name: name });
            GSLogger.log(`Device ${uid.substring(0, 8)}... renamed to "${name}"`);
            return true;
        } catch (e) {
            GSLogger.log(`Error updating device name: ${e.message}`);
            return false;
        }
    },

    async removeDevice(uid) {
        try {
            await deleteDoc(doc(db, "devices", uid));
            GSLogger.log(`Device ${uid.substring(0, 8)}... removed from list.`);
            return true;
        } catch (e) {
            GSLogger.log(`Error removing device: ${e.message}`);
            return false;
        }
    }
};

// --- command-service.js ---
export const CommandService = {
    async requestReport(uid) {
        try {
            const commandData = {
                action: "GENERATE_SUMMARY_NOW",
                targetUserId: uid,
                status: "pending",
                createdAt: serverTimestamp()
            };
            await addDoc(collection(db, "commands"), commandData);
            GSLogger.log(`Report generation requested for device ${uid.substring(0, 8)}...`);
            return true;
        } catch (e) {
            GSLogger.log(`Error requesting report: ${e.message}`);
            return false;
        }
    }
};

// --- state.js ---
export const State = {
    activeUser: 'kuba',
    isDemo: false,
    discoveredUid: null,
    pairings: JSON.parse(localStorage.getItem('SENTINEL_PAIRS_V3') || '{}'),
    cache: {},

    savePairing: (uid) => {
        State.pairings[State.activeUser] = uid;
        localStorage.setItem('SENTINEL_PAIRS_V3', JSON.stringify(State.pairings));
    },

    getLinkedUid: () => {
        return State.pairings[State.activeUser];
    }
};
