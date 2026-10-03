import { cert, initializeApp } from 'firebase-admin/app';
import { getMessaging } from 'firebase-admin/messaging';
import { readFile } from 'node:fs/promises';
import { basename, join } from 'node:path';
import { fileURLToPath } from 'node:url';

// Set the path to your service account JSON file
// export GOOGLE_APPLICATION_CREDENTIALS='/path/to/your/service-account.json'

const templateName = process.argv[2] ?? 'data-message.json';
const templatesDirectory = fileURLToPath(
  new URL('./templates/', import.meta.url)
);

if (
  basename(templateName) !== templateName ||
  !templateName.endsWith('.json')
) {
  console.error(
    'Pass a .json filename inside the templates folder as the first argument.'
  );
  process.exit(1);
}

try {
  const templatePath = join(templatesDirectory, templateName);
  const message = JSON.parse(await readFile(templatePath, 'utf8'));

  if (!message || typeof message !== 'object' || Array.isArray(message)) {
    throw new Error('The template must contain a JSON message object.');
  }

  if (message.notification) {
    throw new Error(
      'The template must be data-only and cannot include notification.'
    );
  }
  if (
    !message.data ||
    Object.values(message.data).some((value) => typeof value !== 'string')
  ) {
    throw new Error('The template must define data with string values only.');
  }
  if (!message.token && !message.topic && !message.condition) {
    throw new Error(
      'The template must define an FCM target: token, topic, or condition.'
    );
  }
  if (message.token === 'PASTE_DEVICE_TOKEN_HERE') {
    throw new Error(
      'Replace the token in the JSON template with the sample app token.'
    );
  }

  // GOOGLE_APPLICATION_CREDENTIALS must point to a private service-account JSON,
  // not the app's google-services.json; keep that key outside the repository.
  const credentialsPath = process.env.GOOGLE_APPLICATION_CREDENTIALS;
  if (!credentialsPath) {
    throw new Error(
      'Set GOOGLE_APPLICATION_CREDENTIALS to the service-account JSON path.'
    );
  }

  console.log(`Using service account credentials: ${credentialsPath}`);
  const serviceAccount = JSON.parse(await readFile(credentialsPath, 'utf8'));
  initializeApp({ credential: cert(serviceAccount) });

  const messageId = await getMessaging().send(message);

  console.log(`Sent data-only message from ${templateName}: ${messageId}`);
} catch (error) {
  console.error('Failed to send FCM message:', error);
  process.exitCode = 1;
}
