

import { db, auth, DataService, State, GSLogger, AIService, AppConfig, KeywordService, DeviceService, CommandService } from "./modules.js";
import { signInAnonymously } from "https://www.gstatic.com/firebasejs/9.22.0/firebase-auth.js";
import { collection, addDoc, serverTimestamp } from "https://www.gstatic.com/firebasejs/9.22.0/firebase-firestore.js";


// --- UI Rendering ---
const renderSidebar = () => {
    const container = document.getElementById('sidebar-items');
    if (!container) return;
    container.innerHTML = "";
    AppConfig.profiles.forEach(p => {
        const div = document.createElement('div');
        div.id = `it-${p.id}`;
        div.className = `item ${State.activeUser === p.id ? 'active' : ''}`;
        div.innerHTML = `
            <div class="avatar">${p.avatar}</div>
            <div class="info" style="flex:1;">
                <div style="display:flex; align-items:center; gap:6px;">
                    <strong>${p.name}</strong>
                    <div id="dot-${p.id}" class="status-dot"></div>
                </div>
                <p style="font-size:11px;">${p.role}</p>
            </div>
            ${AppConfig.profiles.length > 1 ? `<button class="btn-delete-profile" onclick="deleteProfile('${p.id}')" title="Remove profile"><span class="material-symbols-outlined" style="font-size:16px;">close</span></button>` : ''}
        `;
        div.onclick = (e) => {
            if (!e.target.closest('.btn-delete-profile')) {
                switchUser(p.id);
            }
        };
        container.appendChild(div);
    });
};

const renderFeed = (reports) => {
    const feed = document.getElementById('feed');
    if (!feed) return;
    feed.innerHTML = "";

    // We only show data if we have a UID for THIS profile (Linked or Discovered)
    const targetUid = State.getLinkedUid() || State.discoveredUid;

    if (!targetUid) {
        feed.innerHTML = `
            <div style="text-align:center; padding:100px; color:#aaa;">
                <span class="material-symbols-outlined" style="font-size:48px; margin-bottom:16px;">link_off</span><br>
                <strong>Unlinked Profile</strong><br>
                <p style="font-size:13px; margin-top:8px;">Power on a Sentinel device or paste a UID in the sidebar.</p>
            </div>`;
        return;
    }

    if (!reports || reports.length === 0) {
        feed.innerHTML = '<div style="text-align:center; padding:100px; color:#aaa;">Gemini 3: No records found for this user in cloud archives.</div>';
        return;
    }

    // Safety check: ensure we only render reports that belong to the active tunnel
    reports.forEach(r => {
        if (r.userId && r.userId !== targetUid) return; // Prevent crosstalk
        feed.appendChild(createCard(r));
    });
};

const createCard = (data) => {
    const text = data.response || data.summaryText || "Packet empty or encrypted.";
    const risk = data.risk || 0;

    // Advanced threat assessment with 4 levels
    const analyzeThreatLevel = (content, riskScore) => {
        const lower = content.toLowerCase();

        // Critical threat indicators
        const criticalKeywords = ['immediate danger', 'suicide', 'self-harm', 'violence', 'weapon', 'explicit content', 'abuse'];
        const hasCritical = criticalKeywords.some(kw => lower.includes(kw));

        // High concern indicators
        const highConcernKeywords = ['concern', 'inappropriate', 'harmful', 'unsafe', 'warning', 'alert', 'disturbing'];
        const hasHighConcern = highConcernKeywords.some(kw => lower.includes(kw));

        // Medium concern - points of interest/concern
        const mediumConcernPhrases = ['points of concern', 'interest in', 'monitoring recommended', 'worth noting', 'attention', 'firearms', 'weapons'];
        const hasMediumConcern = mediumConcernPhrases.some(phrase => lower.includes(phrase));

        // Safe indicators
        const safeKeywords = ['safe', 'secure', 'normal', 'appropriate', 'educational', 'harmless', 'no concerns', 'no issues'];
        const hasSafe = safeKeywords.some(kw => lower.includes(kw));

        // Determine threat level
        if (riskScore > 0.8 || hasCritical) {
            return { level: 'critical', label: 'CRITICAL THREAT', class: 'risk-critical' };
        } else if (riskScore > 0.6 || (hasHighConcern && !hasSafe)) {
            return { level: 'high', label: 'HIGH CONCERN', class: 'risk-high' };
        } else if (riskScore > 0.3 || hasMediumConcern) {
            return { level: 'medium', label: 'NEEDS REVIEW', class: 'risk-medium' };
        } else {
            return { level: 'safe', label: 'SECURE', class: 'risk-safe' };
        }
    };

    const threat = analyzeThreatLevel(text, risk);

    const div = document.createElement('div');
    div.className = 'report-card';
    div.innerHTML = `
        <div class="card-header">
            <div style="font-size:11px; font-weight:700; color:#888;">SENTINEL GEMINI 3 • ${data.timestamp?.toDate ? data.timestamp.toDate().toLocaleString() : 'LIVE'}</div>
            <div style="display:flex; gap:8px; align-items:center;">
                <div class="risk-pill ${threat.class}">${threat.label}</div>
                <button class="btn-delete-report" data-id="${data.id}" title="Delete report">
                    <span class="material-symbols-outlined" style="font-size:16px;">delete</span>
                </button>
            </div>
        </div>
        <div class="card-body" style="font-size:14px; line-height:1.5;">${marked.parse(text)}</div>
        <div class="tabs">
            <div class="tab active" data-tab="gr-${data.id}">Gemini 3 Search Grounding</div>
            <div class="tab" data-tab="cmd-${data.id}" style="color:var(--google-blue); font-weight:700;">Gemini 3 Commander</div>
        </div>
        <div class="tab-content active" id="gr-${data.id}">
            <div class="grounding-box" id="gb-${data.id}">Verify safety trends and facts.</div>
            <button class="btn-action ground-btn" data-id="${data.id}" style="background:#f1f3f4; color:#333;">RESEARCH TRENDS</button>
        </div>
        <div class="tab-content" id="cmd-${data.id}">
            <div class="action-center-box" id="ac-${data.id}"><button class="btn-action cmd-btn" data-id="${data.id}" style="background:var(--google-blue); color:white;">EVALUATE INTERVENTION</button></div>
        </div>
    `;

    div.querySelectorAll('.tab').forEach(t => {
        t.onclick = (e) => {
            const card = e.currentTarget.closest('.report-card');
            card.querySelectorAll('.tab, .tab-content').forEach(x => x.classList.remove('active'));
            t.classList.add('active');
            card.querySelector(`#${t.dataset.tab}`).classList.add('active');
        };
    });
    div.querySelector('.ground-btn').onclick = () => runGround(data.id);
    div.querySelector('.cmd-btn').onclick = () => runGeminiCommander(data.id);
    div.querySelector('.btn-delete-report').onclick = () => deleteReport(data.id);
    return div;
};

// --- Logic Handlers ---
const runGround = async (id) => {
    const box = document.getElementById(`gb-${id}`);
    const report = State.cache[State.activeUser]?.find(r => r.id === id);
    if (!report) return;
    box.innerHTML = '<div class="blink">Gemini 3: Investigating context...</div>';
    const context = await AIService.investigate(report.response || report.summaryText);
    box.innerHTML = `<div class="insight-text">${marked.parse(context)}</div>`;
};

const runGeminiCommander = async (id) => {
    const box = document.getElementById(`ac-${id}`);
    const report = State.cache[State.activeUser]?.find(r => r.id === id);
    if (!report) return;
    box.innerHTML = '<div class="blink">Gemini 3: Assessing tools...</div>';
    const toolCall = await AIService.evaluateAction(report.response || report.summaryText);
    if (!toolCall || toolCall.name === 'none') {
        box.innerHTML = '<div class="safe-note">Gemini 3: No immediate safety intervention required.</div>';
    } else {
        box.innerHTML = `<div class="tool-suggestion"><strong>Suggested: ${toolCall.name.toUpperCase()}</strong><br><button class="btn-action" style="background:#202124; color:white; width:100%;" onclick="alert('Command Dispatched')">EXECUTE COMMAND</button></div>`;
    }
};

// --- Delete Report ---
const deleteReport = async (reportId) => {
    if (!confirm('Are you sure you want to delete this report?')) return;

    const targetUid = State.getLinkedUid() || State.discoveredUid;
    if (!targetUid) {
        showToast('No device connected', 'error');
        return;
    }

    const success = await DataService.deleteReport(reportId, targetUid);
    if (success) {
        showToast('Report deleted successfully', 'success');
        // Remove from cache and re-render
        State.cache[State.activeUser] = State.cache[State.activeUser].filter(r => r.id !== reportId);
        renderFeed(State.cache[State.activeUser]);
    } else {
        showToast('Failed to delete report', 'error');
    }
};

// --- Toast Notifications ---
const showToast = (message, type = 'info') => {
    const toast = document.createElement('div');
    toast.className = `toast toast-${type}`;
    toast.textContent = message;
    document.body.appendChild(toast);

    setTimeout(() => toast.classList.add('show'), 10);
    setTimeout(() => {
        toast.classList.remove('show');
        setTimeout(() => toast.remove(), 300);
    }, 3000);
};

// --- Request Device Report ---
const requestDeviceReport = async () => {
    const linkedUid = State.getLinkedUid();
    const discoveredUid = State.discoveredUid;
    const targetUid = linkedUid || discoveredUid;

    console.log('🔍 Request Device Report Debug:');
    console.log('  Linked UID:', linkedUid);
    console.log('  Discovered UID:', discoveredUid);
    console.log('  Target UID:', targetUid);
    console.log('  Active User:', State.activeUser);

    if (!targetUid) {
        showToast('No device connected. Please link a device first.', 'error');
        console.error('❌ No UID available for request');
        return;
    }

    const btn = document.getElementById('btn-request');
    btn.disabled = true;
    btn.innerHTML = '<span class="material-symbols-outlined blink">psychology</span> REQUESTING...';

    console.log('📤 Sending command to Firestore for UID:', targetUid);
    const success = await CommandService.requestReport(targetUid);

    if (success) {
        showToast('Report request sent to device', 'success');
        console.log('✅ Command sent successfully');
        setTimeout(() => {
            btn.disabled = false;
            btn.innerHTML = '<span class="material-symbols-outlined">psychology</span> REQUEST DEVICE REPORT';
        }, 3000);
    } else {
        showToast('Failed to send request', 'error');
        console.error('❌ Failed to send command');
        btn.disabled = false;
        btn.innerHTML = '<span class="material-symbols-outlined">psychology</span> REQUEST DEVICE REPORT';
    }
};

// --- Sync & Core ---
const updateUIFromStatus = (status) => {
    const stT = document.getElementById('st-text');
    const stI = document.getElementById('st-icon');
    if (!status || !status.last_seen) return;

    const online = (Date.now() - status.last_seen.toDate().getTime()) < 90000;
    const activeUid = status.userId;

    stT.innerText = online ? 'Pulse Active' : 'Pulse Offline';
    stI.className = 'material-symbols-outlined ' + (online ? 'online' : 'offline blink');
    stI.innerText = online ? 'sensors' : 'sensors_off';

    document.querySelectorAll('.status-dot').forEach(dot => dot.classList.remove('online'));
    if (activeUid && online) {
        // Match Sidebar dots
        AppConfig.profiles.forEach(p => {
            if (State.pairings[p.id] === activeUid) document.getElementById(`dot-${p.id}`)?.classList.add('online');
        });

        // SMART DISCOVERY: auto-link if profile is empty
        if (!State.getLinkedUid() && State.discoveredUid !== activeUid) {
            State.discoveredUid = activeUid;
            GSLogger.log(`Discovery: Heartbeat from ${activeUid.substring(0, 8)}... recovering history.`);
            initUserSync();
        }
    }
};

const initUserSync = () => {
    const targetUid = State.getLinkedUid() || State.discoveredUid;
    const profileId = State.activeUser;

    if (targetUid) {
        DataService.subscribeReports(targetUid, (r) => {
            if (State.activeUser === profileId) {
                State.cache[profileId] = r;
                renderFeed(r);
                updatePairingUI();
            }
        });
    } else {
        renderFeed([]);
        updatePairingUI();
    }
};

const updatePairingUI = () => {
    const profile = AppConfig.profiles.find(p => p.id === State.activeUser);
    const linked = State.getLinkedUid();
    const discovered = State.discoveredUid;

    document.getElementById('view-title').innerText = `${profile.name}'s Hub`;
    document.getElementById('view-subtitle').innerText = `Sentinel Monitoring • ${profile.role}`;

    const badge = document.getElementById('sync-badge');
    const info = document.getElementById('sync-info');
    const input = document.getElementById('uid-input');
    const unlinkBtn = document.getElementById('btn-unlink');

    if (linked) {
        badge.innerText = "Linked & Secure";
        badge.className = "status-badge badge-active";
        info.innerHTML = `Linked to: <code style="font-size:9px;">${linked.substring(0, 12)}...</code>`;
        input.value = linked;
        if (unlinkBtn) unlinkBtn.style.display = 'block';
    } else if (discovered) {
        badge.innerText = "Device Discovered";
        badge.className = "status-badge badge-pending";
        info.innerHTML = `Recovering history from ${discovered.substring(0, 6)}...<br><button onclick="saveDiscover()" style="font-size:9px; border:none; padding:4px; border-radius:4px; cursor:pointer; background:var(--google-blue); color:white; margin-top:4px;">LINK PERMANENTLY</button>`;
        input.value = discovered;
        if (unlinkBtn) unlinkBtn.style.display = 'none';
    } else {
        badge.innerText = "Disconnected";
        badge.className = "status-badge badge-pending";
        info.innerText = "Pair a device to start Gemini 3 Pulse.";
        input.value = ""; // Always clear when no device
        input.placeholder = "Paste UID from phone...";
        if (unlinkBtn) unlinkBtn.style.display = 'none';
    }
};

window.unlinkDevice = () => {
    if (!confirm('Are you sure you want to unlink this device? Historical data will remain accessible.')) return;

    const currentUid = State.getLinkedUid();
    delete State.pairings[State.activeUser];
    localStorage.setItem('SENTINEL_PAIRS_V3', JSON.stringify(State.pairings));

    GSLogger.log(`Device unlinked from ${State.activeUser}`);
    showToast('Device unlinked successfully', 'success');

    // Stop listening and clear feed
    DataService.stopReports();
    State.cache[State.activeUser] = [];
    renderFeed([]);
    updatePairingUI();
};

window.saveDiscover = () => { if (State.discoveredUid) window.saveUid(State.discoveredUid); };

window.switchUser = (id) => {
    State.activeUser = id;
    GSLogger.log(`Switch: Entering secure workspace for ${id.toUpperCase()}`);
    renderSidebar();

    // Clear feed immediately for isolation
    document.getElementById('feed').innerHTML = '<div style="text-align:center; padding:100px; color:#aaa;">Gemini 3: Re-authenticating chloud stream...</div>';

    DataService.stopReports();
    initUserSync();
};

window.saveUid = (manualVal) => {
    const v = manualVal || document.getElementById('uid-input').value.trim();
    if (!v) {
        showToast('Please enter a valid UID', 'error');
        return;
    }
    if (v.length < 10) {
        showToast('UID seems too short. Please check and try again.', 'error');
        return;
    }

    // Check if user already has a linked device
    const existingUid = State.getLinkedUid();
    if (existingUid && existingUid !== v) {
        const confirmChange = confirm(
            `⚠️ WARNING: This profile is already linked to device ${existingUid.substring(0, 12)}...\n\n` +
            `Changing to a different UID will:\n` +
            `• Disconnect the current device\n` +
            `• Clear all visible reports for "${State.activeUser}"\n` +
            `• Connect to a new device with UID: ${v.substring(0, 12)}...\n\n` +
            `Historical data will remain in Firestore but won't be visible unless you reconnect the original device.\n\n` +
            `Are you sure you want to proceed?`
        );

        if (!confirmChange) {
            showToast('Connection change cancelled', 'info');
            return;
        }

        // User confirmed - clear cache before switching
        State.cache[State.activeUser] = [];
        DataService.stopReports();
    }

    State.savePairing(v);
    GSLogger.log(`Pairing: ${State.activeUser} is now permanently linked to ${v.substring(0, 8)}...`);
    showToast(`Device linked successfully!`, 'success');
    initUserSync();
};

window.showUIDDebugInfo = () => {
    const currentUID = State.getLinkedUid();
    const allPairings = Object.entries(State.pairings)
        .map(([profile, uid]) => `  • ${profile}: ${uid.substring(0, 20)}...`)
        .join('\n');

    const message =
        `🔧 UID DEBUG INFO\n\n` +
        `Current Profile: ${State.activeUser}\n` +
        `Linked UID: ${currentUID ? currentUID : 'NOT LINKED'}\n\n` +
        `All Pairings:\n${allPairings || '  (none)'}\n\n` +
        `📋 Full UID copied to console.\n` +
        `Open browser console (F12) for recovery tools.`;

    alert(message);
    console.log('=== FULL UID MAPPINGS ===');
    console.log(State.pairings);
    console.log('\n💡 To fix incorrect UID, use:');
    console.log('debugFixUID("profileId", "correctUID")');
};

window.toggleConsole = () => {
    const log = document.getElementById('gs-logger');
    log.style.display = log.style.display === 'block' ? 'none' : 'block';
};

window.toggleDemo = () => {
    State.isDemo = !State.isDemo;
    document.getElementById('demo-bar').style.display = State.isDemo ? 'block' : 'none';
    document.getElementById('mock-box').style.display = State.isDemo ? 'block' : 'none';

    // Update button label
    const demoLabel = document.getElementById('demo-label');
    if (demoLabel) {
        demoLabel.textContent = State.isDemo ? 'Exit Demo' : 'Enter Demo';
    }
};

window.triggerMock = () => {
    const m = { id: 'mock-' + Date.now(), timestamp: { toDate: () => new Date() }, risk: 0.9, response: "🚨 THREAT: Demo Mode. Phishing keywords detected in WhatsApp chat with unverified number." };
    State.cache[State.activeUser] = [m, ...(State.cache[State.activeUser] || [])];
    renderFeed(State.cache[State.activeUser]);
};

// --- Keyword Management ---
const renderKeywords = (keywords) => {
    const container = document.getElementById('keyword-list');
    if (!container) return;

    container.innerHTML = '';
    if (keywords.length === 0) {
        container.innerHTML = '<div style="color:#888; font-size:10px; padding:8px;">No keywords configured</div>';
        return;
    }

    keywords.forEach(kw => {
        const chip = document.createElement('div');
        chip.className = 'keyword-chip';
        chip.innerHTML = `
            <span>${kw}</span>
            <button onclick="removeKeyword('${kw}')" title="Remove">×</button>
        `;
        container.appendChild(chip);
    });
};

window.addKeyword = async () => {
    const input = document.getElementById('keyword-input');
    const keyword = input.value.trim();

    if (!keyword) {
        showToast('Please enter a keyword', 'error');
        return;
    }

    const success = await KeywordService.addKeyword(keyword);
    if (success) {
        showToast(`Keyword "${keyword}" added`, 'success');
        input.value = '';
    } else {
        showToast('Failed to add keyword', 'error');
    }
};

window.removeKeyword = async (keyword) => {
    if (!confirm(`Remove keyword "${keyword}"?`)) return;

    const success = await KeywordService.removeKeyword(keyword);
    if (success) {
        showToast(`Keyword "${keyword}" removed`, 'success');
    } else {
        showToast('Failed to remove keyword', 'error');
    }
};

window.deleteProfile = (profileId) => {
    if (AppConfig.profiles.length <= 1) {
        showToast('Cannot delete the last profile', 'error');
        return;
    }

    const profile = AppConfig.profiles.find(p => p.id === profileId);
    if (!confirm(`Remove profile "${profile.name}"? All linked data will be preserved but profile will be removed from sidebar.`)) return;

    // Remove from config
    AppConfig.profiles = AppConfig.profiles.filter(p => p.id !== profileId);

    // Remove pairing
    delete State.pairings[profileId];
    localStorage.setItem('SENTINEL_PAIRS_V3', JSON.stringify(State.pairings));

    // If deleting active user, switch to first remaining profile
    if (State.activeUser === profileId) {
        window.switchUser(AppConfig.profiles[0].id);
    }

    renderSidebar();
    showToast(`Profile "${profile.name}" removed`, 'success');
    GSLogger.log(`Profile ${profileId} removed from sidebar`);
};

// --- Boot ---
signInAnonymously(auth).then(u => {
    renderSidebar();
    DataService.subscribeStatus(updateUIFromStatus);
    window.switchUser('kuba');

    // Attach button handler
    document.getElementById('btn-request')?.addEventListener('click', requestDeviceReport);

    // Subscribe to keywords
    KeywordService.subscribeKeywords(renderKeywords);
});

// --- DEBUG TOOLS (accessible via browser console) ---
window.debugShowPairings = () => {
    console.log('=== CURRENT UID PAIRINGS ===');
    console.log('State.pairings:', State.pairings);
    console.log('LocalStorage:', localStorage.getItem('SENTINEL_PAIRS_V3'));
    console.log('\nActive User:', State.activeUser);
    console.log('Linked UID for active user:', State.getLinkedUid());
    console.log('\n=== ALL PROFILES ===');
    AppConfig.profiles.forEach(p => {
        console.log(`${p.name} (${p.id}):`, State.pairings[p.id] || 'NOT LINKED');
    });
    return State.pairings;
};

window.debugFixUID = (profileId, correctUID) => {
    if (!profileId || !correctUID) {
        console.log('Usage: debugFixUID("profileId", "correctUID")');
        console.log('Example: debugFixUID("kuba", "your-firebase-uid-here")');
        console.log('\nAvailable profiles:', AppConfig.profiles.map(p => p.id));
        return;
    }

    State.pairings[profileId] = correctUID;
    localStorage.setItem('SENTINEL_PAIRS_V3', JSON.stringify(State.pairings));
    console.log(`✅ Fixed! ${profileId} is now linked to ${correctUID.substring(0, 12)}...`);
    console.log('Refreshing UI...');

    if (State.activeUser === profileId) {
        initUserSync();
    }

    showToast(`UID restored for ${profileId}`, 'success');
};

window.debugClearAllPairings = () => {
    if (confirm('⚠️ This will clear ALL UID pairings. Continue?')) {
        State.pairings = {};
        localStorage.setItem('SENTINEL_PAIRS_V3', JSON.stringify(State.pairings));
        console.log('✅ All pairings cleared');
        location.reload();
    }
};

console.log('%c🔧 DEBUG TOOLS AVAILABLE', 'color: #4285f4; font-weight: bold; font-size: 14px;');
console.log('• debugShowPairings() - Show current UID mappings');
console.log('• debugFixUID(profileId, correctUID) - Restore correct UID');
console.log('• debugClearAllPairings() - Clear all pairings (requires confirmation)');

