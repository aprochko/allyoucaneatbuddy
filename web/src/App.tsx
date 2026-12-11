import { Navigate, Route, Routes } from "react-router";
import { useMe } from "./api/hooks";
import { TabBar } from "./components/TabBar";
import { AddFood } from "./pages/AddFood";
import { Family, Member, NewMember } from "./pages/Family";
import { Login } from "./pages/Login";
import { Settings } from "./pages/Settings";
import { Today } from "./pages/Today";
import { Welcome } from "./pages/Welcome";

export function App() {
  const { data: me, isLoading } = useMe();
  return (
    <>
      <div className="mesh" />
      {isLoading ? null : !me ? (
        <Login />
      ) : !me.profileId ? (
        <Welcome />
      ) : (
        <>
          <Routes>
            <Route path="/" element={<Today />} />
            <Route path="/add" element={<AddFood />} />
            <Route path="/family" element={<Family />} />
            <Route path="/family/new" element={<NewMember />} />
            <Route path="/family/:id" element={<Member />} />
            <Route path="/settings" element={<Settings />} />
            <Route path="*" element={<Navigate to="/" replace />} />
          </Routes>
          <TabBar />
        </>
      )}
    </>
  );
}
