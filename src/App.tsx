import { useEffect } from 'react';
import { useCharacterStore } from './application/characterStore';
import { EntryView } from './presentation/EntryView';
import { ServerConnection } from './presentation/ServerConnection';
import { CreateView } from './presentation/CreateView';
import { RosterView } from './presentation/RosterView';
import { DeckEditor } from './presentation/DeckEditor';
import { Sheet } from './presentation/Sheet';
import { TableDrawToast } from './presentation/TableDrawToast';

export function App() {
  const view = useCharacterStore((s) => s.view);
  const serverOffline = useCharacterStore((s) => s.serverOffline);
  const roomName = useCharacterStore((s) => s.roomName);
  const role = useCharacterStore((s) => s.role);
  const startRoomStream = useCharacterStore((s) => s.startRoomStream);

  // ADR-002: once inside a room, keep the server's event stream open for the whole stay.
  const inRoom = !!role && view !== 'entry' && roomName.trim() !== '';
  useEffect(() => {
    if (!inRoom) return;
    return startRoomStream();
  }, [inRoom, roomName, startRoomStream]);

  return (
    <main className="app">
      {serverOffline && (
        <div className="offline-banner">
          Server unreachable — the sheet is read-only until it returns.
          {view !== 'entry' && <ServerConnection reloadOnApply />}
        </div>
      )}
      <TableDrawToast />
      {view === 'entry' && <EntryView />}
      {view === 'create' && <CreateView />}
      {view === 'roster' && <RosterView />}
      {view === 'deck' && <DeckEditor />}
      {view === 'sheet' && <Sheet />}
    </main>
  );
}
