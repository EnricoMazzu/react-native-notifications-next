import { useEffect, useState } from 'react';
import {
  Alert,
  Platform,
  ScrollView,
  StyleSheet,
  Text,
  TouchableOpacity,
  View,
} from 'react-native';
import {
  checkNotifications,
  openSettings,
  requestNotifications,
  RESULTS,
} from 'react-native-permissions';
import { SafeAreaProvider, SafeAreaView } from 'react-native-safe-area-context';
import { Notifications } from 'react-native-notifications-next';
import type {
  EventSubscription,
  NotificationPayload,
  Registered,
  RegistrationError,
} from 'react-native-notifications-next';

type LogEntry = { time: string; label: string; body: string };

const LABEL_COLORS: Record<string, string> = {
  'token': '#34C759',
  'token-deleted': '#FF3B30',
  'reg-failed': '#FF3B30',
  'foreground': '#007AFF',
  'opened': '#AF52DE',
  'background': '#FF9500',
  'initial': '#5856D6',
  'permission-denied': '#FF3B30',
  'permission-error': '#FF3B30',
};

function ts() {
  return new Date().toISOString().substring(11, 23);
}

function notifSummary(n: NotificationPayload) {
  return JSON.stringify(n.payload);
}

export default function App() {
  const [token, setToken] = useState<string | null>(null);
  const [log, setLog] = useState<LogEntry[]>([]);
  const [initialNotification, setInitialNotification] =
    useState<NotificationPayload | null>(null);

  function addLog(label: string, body: string) {
    setLog((prev) => [{ time: ts(), label, body }, ...prev]);
  }

  async function registerForPushNotifications() {
    try {
      const { status: currentStatus } = await checkNotifications();
      if (currentStatus !== RESULTS.GRANTED) {
        const { status: requestedStatus } = await requestNotifications([
          'alert',
          'sound',
        ]);
        if (requestedStatus === RESULTS.BLOCKED) {
          addLog('permission-denied', requestedStatus);
          Alert.alert(
            'Notification permission blocked',
            'Enable notifications for this app in system settings to receive push notifications.',
            [
              { text: 'Cancel', style: 'cancel' },
              {
                text: 'Open settings',
                onPress: () => {
                  openSettings('notifications');
                },
              },
            ]
          );
          return;
        }
        if (requestedStatus !== RESULTS.GRANTED) {
          addLog('permission-denied', requestedStatus);
          return;
        }
      }
    } catch (error) {
      addLog(
        'permission-error',
        error instanceof Error ? error.message : String(error)
      );
      return;
    }
    Notifications.registerRemoteNotifications();
  }

  async function deleteToken() {
    if (Platform.OS === 'ios') {
      Notifications.ios.abandonPermissions();
      setToken(null);
      addLog('token-deleted', 'APNs token invalidated');
    } else {
      try {
        await Notifications.android.deleteToken(true);
        setToken(null);
        addLog('token-deleted', 'FCM token deleted');
      } catch {
        addLog('token-delete-failed', 'Failed to delete FCM token');
      }
    }
  }

  useEffect(() => {
    const subs: EventSubscription[] = [];

    subs.push(
      Notifications.events().registerRemoteNotificationsRegistered(
        (event: Registered) => {
          setToken(event.deviceToken);
          addLog('token', event.deviceToken);
        }
      )
    );

    subs.push(
      Notifications.events().registerRemoteNotificationsRegistrationFailed(
        (err: RegistrationError) => {
          addLog('reg-failed', `[${err.code}] ${err.localizedDescription}`);
        }
      )
    );

    subs.push(
      Notifications.events().registerNotificationReceivedForeground(
        (n: NotificationPayload) => addLog('foreground', notifSummary(n))
      )
    );

    subs.push(
      Notifications.events().registerNotificationOpened(
        (n: NotificationPayload) => addLog('opened', notifSummary(n))
      )
    );

    subs.push(
      Notifications.events().registerNotificationReceivedBackground(
        (n: NotificationPayload) => addLog('background', notifSummary(n))
      )
    );

    Notifications.getInitialNotification().then((n) => {
      if (n) {
        setInitialNotification(n);
        addLog('initial', notifSummary(n));
      }
    });

    return () => subs.forEach((s) => s.remove());
  }, []);

  return (
    <SafeAreaProvider>
      <SafeAreaView style={styles.safe}>
        <View style={styles.container}>
          {/* Header */}
          <View style={styles.header}>
            <Text style={styles.title}>NotificationsNext</Text>
            <Text style={styles.subtitle}>{Platform.OS} · example</Text>
          </View>

          {/* Register button */}
          <RegisterTokenButton onPress={registerForPushNotifications} />

          {/* Delete token button */}
          <UnregisterButton onPress={deleteToken} />

          {/* Info cards */}
          <View style={styles.cards}>
            <InfoCard label="Token" value={token ?? '—'} mono />
            {initialNotification && (
              <InfoCard
                label="Initial notification"
                value={notifSummary(initialNotification)}
                accent="#5856D6"
              />
            )}
          </View>

          {/* Log */}
          <LogView log={log} onClear={() => setLog([])} />
        </View>
      </SafeAreaView>
    </SafeAreaProvider>
  );
}

function InfoCard({
  label,
  value,
  mono = false,
  accent = '#007AFF',
}: {
  label: string;
  value: string;
  mono?: boolean;
  accent?: string;
}) {
  return (
    <View style={styles.card}>
      <Text style={[styles.cardLabel, { color: accent }]}>{label}</Text>
      <Text
        style={[styles.cardValue, mono && styles.cardValueMono]}
        numberOfLines={2}
      >
        {value}
      </Text>
    </View>
  );
}

function LogRow({ entry }: { entry: LogEntry }) {
  const color = LABEL_COLORS[entry.label] ?? '#8E8E93';
  return (
    <View style={styles.logRow}>
      <View style={[styles.logDot, { backgroundColor: color }]} />
      <View style={styles.logContent2}>
        <View style={styles.logMeta}>
          <Text style={[styles.logLabel, { color }]}>{entry.label}</Text>
          <Text style={styles.logTime}>{entry.time}</Text>
        </View>
        <Text style={styles.logBody} numberOfLines={4}>
          {entry.body}
        </Text>
      </View>
    </View>
  );
}

function RegisterTokenButton({ onPress }: { onPress: () => void }) {
  return (
    <TouchableOpacity
      style={styles.button}
      onPress={onPress}
      activeOpacity={0.8}
    >
      <Text style={styles.buttonText}>Register for push notifications</Text>
    </TouchableOpacity>
  );
}

function UnregisterButton({ onPress }: { onPress: () => void }) {
  return (
    <TouchableOpacity
      style={[styles.button, styles.buttonDelete]}
      onPress={onPress}
      activeOpacity={0.8}
    >
      <Text style={styles.buttonText}>Delete token</Text>
    </TouchableOpacity>
  );
}

function LogView({ log, onClear }: { log: LogEntry[]; onClear: () => void }) {
  return (
    <>
      <View style={styles.logHeader}>
        <Text style={styles.sectionTitle}>Event log</Text>
        {log.length > 0 && (
          <TouchableOpacity onPress={onClear}>
            <Text style={styles.clearBtn}>Clear</Text>
          </TouchableOpacity>
        )}
      </View>

      <ScrollView style={styles.log} contentContainerStyle={styles.logContent}>
        {log.length === 0 ? (
          <Text style={styles.empty}>No events yet</Text>
        ) : (
          log.map((e, i) => <LogRow key={i} entry={e} />)
        )}
      </ScrollView>
    </>
  );
}

const styles = StyleSheet.create({
  safe: {
    flex: 1,
    backgroundColor: '#F2F2F7',
  },
  container: {
    flex: 1,
    paddingHorizontal: 20,
    paddingTop: 16,
  },

  // Header
  header: {
    marginBottom: 24,
  },
  title: {
    fontSize: 28,
    fontWeight: '700',
    color: '#1C1C1E',
    letterSpacing: -0.5,
  },
  subtitle: {
    fontSize: 14,
    color: '#8E8E93',
    marginTop: 2,
  },

  // Button
  button: {
    backgroundColor: '#007AFF',
    borderRadius: 14,
    paddingVertical: 15,
    alignItems: 'center',
    marginBottom: 20,
    shadowColor: '#007AFF',
    shadowOffset: { width: 0, height: 4 },
    shadowOpacity: 0.3,
    shadowRadius: 8,
    elevation: 4,
  },
  buttonDelete: {
    backgroundColor: '#FF3B30',
    shadowColor: '#FF3B30',
    marginBottom: 20,
  },
  buttonText: {
    color: '#fff',
    fontWeight: '600',
    fontSize: 16,
  },

  // Info cards
  cards: {
    gap: 10,
    marginBottom: 24,
  },
  card: {
    backgroundColor: '#fff',
    borderRadius: 14,
    paddingVertical: 12,
    paddingHorizontal: 16,
    shadowColor: '#000',
    shadowOffset: { width: 0, height: 1 },
    shadowOpacity: 0.06,
    shadowRadius: 4,
    elevation: 1,
  },
  cardLabel: {
    fontSize: 11,
    fontWeight: '700',
    textTransform: 'uppercase',
    letterSpacing: 0.5,
    marginBottom: 4,
  },
  cardValue: {
    fontSize: 14,
    color: '#1C1C1E',
  },
  cardValueMono: {
    fontFamily: Platform.select({ ios: 'Menlo', android: 'monospace' }),
    fontSize: 12,
    color: '#3A3A3C',
  },

  // Log section
  logHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    marginBottom: 10,
  },
  sectionTitle: {
    fontSize: 13,
    fontWeight: '700',
    color: '#3A3A3C',
    textTransform: 'uppercase',
    letterSpacing: 0.5,
  },
  clearBtn: {
    fontSize: 13,
    color: '#FF3B30',
    fontWeight: '500',
  },
  log: {
    flex: 1,
    backgroundColor: '#fff',
    borderRadius: 14,
    shadowColor: '#000',
    shadowOffset: { width: 0, height: 1 },
    shadowOpacity: 0.06,
    shadowRadius: 4,
    elevation: 1,
  },
  logContent: {
    padding: 14,
    gap: 12,
  },
  empty: {
    color: '#C7C7CC',
    fontStyle: 'italic',
    fontSize: 14,
    textAlign: 'center',
    paddingVertical: 20,
  },

  // Log row
  logRow: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    gap: 10,
  },
  logDot: {
    width: 8,
    height: 8,
    borderRadius: 4,
    marginTop: 5,
    flexShrink: 0,
  },
  logContent2: {
    flex: 1,
  },
  logMeta: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    marginBottom: 2,
  },
  logLabel: {
    fontSize: 12,
    fontWeight: '700',
  },
  logTime: {
    fontSize: 11,
    color: '#C7C7CC',
    fontVariant: ['tabular-nums'],
  },
  logBody: {
    fontSize: 13,
    color: '#3A3A3C',
    lineHeight: 18,
  },
});
