import { Plan } from "./pages/Plan";
import { Navigate, Route, Routes } from "react-router";
import { useMe } from "./api/hooks";
import { SideNav, TabBar } from "./components/TabBar";
import { Toaster } from "./components/Toast";
import { Progress } from "./pages/Progress";
import { AddFood } from "./pages/AddFood";
import { Chat } from "./pages/Chat";
import { DishPage, Dishes } from "./pages/Dishes";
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
          <SideNav />
          <div className="lg:pl-60">
          <Routes>
            <Route path="/" element={<Today />} />
            <Route path="/add" element={<AddFood />} />
            <Route path="/chat" element={<Chat />} />
            <Route path="/family" element={<Family />} />
            <Route path="/family/new" element={<NewMember />} />
            <Route path="/family/:id" element={<Member />} />
            <Route path="/progress" element={<Progress />} />
            <Route path="/plan" element={<Plan />} />
            <Route path="/settings" element={<Settings />} />
            <Route path="/dishes" element={<Dishes />} />
            <Route path="/dishes/:id" element={<DishPage />} />
            <Route path="*" element={<Navigate to="/" replace />} />
          </Routes>
          </div>
          <TabBar />
          <Toaster />
        </>
      )}
    </>
  );
}
